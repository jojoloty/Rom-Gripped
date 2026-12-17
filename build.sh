#!/bin/sh
# Linux ou WSL. Il faut : JDK 17+, SDK Android (ANDROID_HOME) avec platforms;android-3 et build-tools.
set -e
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
AJ="$ANDROID_HOME/platforms/android-3/android.jar"
mkdir -p libs out/classes assets
V=1.78.1
for n in bcprov bcutil bctls; do
  [ -f libs/$n.jar ] || curl -fLo libs/$n.jar https://repo1.maven.org/maven2/org/bouncycastle/$n-jdk15to18/$V/$n-jdk15to18-$V.jar
done
[ -d libs/proguard-7.4.2 ] || { curl -fLo libs/pg.zip https://github.com/Guardsquare/proguard/releases/download/v7.4.2/proguard-7.4.2.zip; unzip -q libs/pg.zip -d libs; }
[ -f assets/cacert.pem ] || curl -fLo assets/cacert.pem https://curl.se/ca/cacert.pem
CP="libs/bcprov.jar:libs/bcutil.jar:libs/bctls.jar"
javac -encoding UTF-8 --release 8 -cp "$AJ:$CP" -d out/classes src/com/romg/*.java
F='(!META-INF/**)'
java -jar libs/proguard-7.4.2/lib/proguard.jar -injars out/classes -injars "libs/bcprov.jar$F" \
  -injars "libs/bcutil.jar$F" -injars "libs/bctls.jar$F" -outjars out/app.jar \
  -libraryjars "$AJ" -libraryjars "$JAVA_HOME/jmods/java.base.jmod(!**.jar;!module-info.class)" @proguard.pro
"$BT/d8" --release --min-api 3 --lib "$AJ" --output out out/app.jar
"$BT/aapt" package -f -M AndroidManifest.xml -S res -A assets -I "$AJ" -F out/unsigned.apk
(cd out && zip -q unsigned.apk classes*.dex)
"$BT/zipalign" -f 4 out/unsigned.apk out/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname CN=debug
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --min-sdk-version 3 --out out/romg.apk out/aligned.apk
ls out/classes*.dex; echo "APK : out/romg.apk"
