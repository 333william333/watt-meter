#!/bin/bash
# Builds, signs and tests the app without the Android SDK. Needs Linux, JDK 17+ and Gradle 8.
#   KEY=my.p12 KEY_PASS=secret ./build.sh     (without KEY a throwaway key is made)
set -e
cd "$(dirname "$0")"
VERSION_NAME=1.1
VERSION_CODE=2
APP=../app/src/main
KEY=${KEY:-out-key.p12}
KEY_PASS=${KEY_PASS:-android}

[ -f libs/android.jar ] || gradle -q collect
[ -f libs/aapt2 ] || { unzip -qo libs/aapt2.jar aapt2 -d libs && chmod +x libs/aapt2; }
rm -rf out && mkdir -p out/classes out/dex out/gen out/testres/com/android/tools

libs/aapt2 compile --dir $APP/res -o out/res.zip
sed 's/<manifest /<manifest package="se.wattmatare.app" /' $APP/AndroidManifest.xml > out/AndroidManifest.xml
libs/aapt2 link -o out/base.apk -I libs/android.jar --manifest out/AndroidManifest.xml --java out/gen --auto-add-overlay \
  --min-sdk-version 26 --target-sdk-version 34 --compile-sdk-version-code 34 --compile-sdk-version-name 14 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME out/res.zip

javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -cp libs/android.jar -d out/classes $(find $APP/java out/gen -name '*.java')
JDK=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
java -cp "libs/tools/*" com.android.tools.r8.D8 --release --min-api 26 --lib libs/android.jar --lib "$JDK" \
  --output out/dex $(find out/classes -name '*.class')
cp out/base.apk out/unsigned.apk
(cd out/dex && zip -q ../unsigned.apk classes.dex)

[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -storepass "$KEY_PASS" -alias app \
  -keyalg RSA -keysize 3072 -validity 12000 -dname "CN=Watt Meter"
javac -cp "libs/tools/*" -d out Sign.java
KEY_PASS="$KEY_PASS" java -cp "out:libs/tools/*" Sign out/unsigned.apk "out/WattMeter-$VERSION_NAME.apk" "$KEY"

cat > out/testres/com/android/tools/test_config.properties <<P
android_merged_manifest=$PWD/out/AndroidManifest.xml
android_resource_apk=$PWD/out/base.apk
android_custom_package=se.wattmatare.app
P
gradle test
echo "Done: tools/out/WattMeter-$VERSION_NAME.apk"
