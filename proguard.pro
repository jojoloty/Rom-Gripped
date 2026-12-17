# Le renommage déplace Bouncy Castle : Android 1.5 en contient déjà une vieille version.
-keep public class com.romg.Main
-repackageclasses 'com.romg.x'
-allowaccessmodification
-dontoptimize
-dontwarn org.bouncycastle.**
-dontnote **
