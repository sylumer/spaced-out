#!/bin/bash
# Test, build and check a signed release of the committed version, with its user guide. Writes to dist/; publishes nothing.
# The guide needs pandoc and typst (brew install pandoc typst), and a Mac for the fonts.
set -euo pipefail
cd "$(dirname "$0")/.."

SIGNER=ff4db797a8066f63c07ca026d3c252c789d1642728f92743f6d8f2283a070b40 # release certificate: updates only install over the same one
SDK=${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}
die() { echo "release: $*" >&2; exit 1; }

version=$(sed -n "s/.*versionName '\(.*\)'.*/\1/p" app/build.gradle)
code=$(sed -n 's/.*versionCode \([0-9]*\).*/\1/p' app/build.gradle)
[ -n "$version" ] && [ -n "$code" ] || die "no version in app/build.gradle"

[ -z "$(git status --porcelain)" ] || die "uncommitted changes"
if tag=$(git describe --exact-match --tags --match 'v*' 2>/dev/null); then
  [ "$tag" = "v$version" ] || die "tag $tag does not match version $version"
fi
if last=$(git describe --tags --abbrev=0 --match 'v*' HEAD^ 2>/dev/null); then
  was=$(git show "$last:app/build.gradle" | sed -n 's/.*versionCode \([0-9]*\).*/\1/p')
  [ "$code" -gt "$was" ] || die "versionCode $code must be higher than $was in $last"
fi

rm -rf dist && mkdir dist
awk -v h="## [$version]" 'index($0, h) == 1 { on = 1; next } /^## / { on = 0 } on' CHANGELOG.md | sed '/./,$!d' > dist/notes.md
[ -s dist/notes.md ] || die "no changelog section for $version"
grep -qF "## [$version] - Unreleased" CHANGELOG.md && echo "Note: the changelog still says $version is unreleased."

./gradlew :app:testDebugUnitTest :app:assembleRelease --console=plain -q
apk=app/build/outputs/apk/release/app-release.apk
[ -f "$apk" ] || die "no signed APK: is the signing properties file in place?"

tools=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
"$tools/apksigner" verify --print-certs "$apk" | grep -q "SHA-256 digest: $SIGNER" || die "not signed with the release key"
"$tools/aapt2" dump badging "$apk" > dist/badging.txt
grep -q "versionCode='$code' versionName='$version'" dist/badging.txt || die "the APK has the wrong version"
! grep -q 'android.permission.INTERNET' dist/badging.txt || die "the APK asks for internet permission"
rm dist/badging.txt
unzip -l "$apk" > dist/files.txt
for f in LICENSE NOTICE LINEAGE-AND-ATTRIBUTION.md THIRD-PARTY-NOTICES.md; do
  grep -q "assets/licences/$f" dist/files.txt || die "$f is missing from the APK"
done
rm dist/files.txt

cp "$apk" dist/Spaced-Out.apk
docs/build-guide.sh > /dev/null
(cd dist && shasum -a 256 Spaced-Out.apk > Spaced-Out.apk.sha256)
echo "Spaced Out $version ($code) is in dist/. To publish, once tagged v$version and pushed:"
echo "  gh release create v$version dist/Spaced-Out.apk dist/Spaced-Out.apk.sha256 dist/Spaced-Out-Guide.pdf --title 'Spaced Out $version' --notes-file dist/notes.md"
