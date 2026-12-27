{
  lib,
  stdenv,
  androidenv,
  gradle_9,
  jdk21,
  writeShellApplication,
}:

let
  jdk = jdk21;
  gradle = gradle_9.override { java = jdk; };

  # Keep in sync with compileSdk and buildTools in gradle/libs.versions.toml.
  buildToolsVersion = "37.0.0";
  androidSdk =
    (androidenv.composeAndroidPackages {
      platformVersions = [ "37.2" ];
      buildToolsVersions = [ buildToolsVersion ];
    }).androidsdk;
  androidHome = "${androidSdk}/libexec/android-sdk";
  buildTools = "${androidHome}/build-tools/${buildToolsVersion}";
  aapt2 = "${buildTools}/aapt2";
in
stdenv.mkDerivation (finalAttrs: {
  pname = "orientation-wallpaper";
  version = "1.0.1";

  src = lib.fileset.toSource {
    root = ../.;
    fileset = lib.fileset.unions [
      ../app
      ../core
      ../gradle
      ../build.gradle.kts
      ../settings.gradle.kts
      ../gradle.properties
    ];
  };

  nativeBuildInputs = [
    gradle
    jdk
  ];

  # Regenerate with `nix run .#update-deps` after changing any dependency.
  mitmCache = gradle.fetchDeps {
    pkg = finalAttrs.finalPackage;
    data = ./deps.json;
  };

  env.ANDROID_HOME = androidHome;

  gradleFlags = [
    "-PversionName=${finalAttrs.version}"
    "-Pandroid.aapt2FromMavenOverride=${aapt2}"
    "-Pkotlin.compiler.execution.strategy=in-process"
  ];

  preBuild = ''
    export ANDROID_USER_HOME="$(mktemp -d)"
  '';

  gradleBuildTask = "assembleDebug";
  gradleCheckTask = "test assertNoGooglePlayServices";
  gradleUpdateTask = "assembleDebug test lint assertNoGooglePlayServices";
  doCheck = true;

  installPhase = ''
    runHook preInstall
    install -Dm644 app/build/outputs/apk/debug/*.apk "$out/OrientationWallpaper-$version-debug.apk"
    runHook postInstall
  '';

  dontFixup = true;

  passthru = {
    inherit jdk androidHome aapt2;

    lint = finalAttrs.finalPackage.overrideAttrs {
      pname = "orientation-wallpaper-lint";
      gradleBuildTask = "lint";
      doCheck = false;
      installPhase = ''
        mkdir -p "$out"
        cp app/build/reports/lint-results-*.html "$out/"
      '';
    };

    # The sandbox has no lasting key, so each build is signed differently and
    # Android would refuse to install one over another. This signs outside it.
    signLocally = writeShellApplication {
      name = "orientation-wallpaper-apk";
      runtimeInputs = [ jdk ];
      text = ''
        keystore="''${ANDROID_USER_HOME:-$HOME/.android}/debug.keystore"
        if [ ! -e "$keystore" ]; then
          mkdir -p "$(dirname "$keystore")"
          keytool -genkeypair -keystore "$keystore" -storetype PKCS12 \
            -alias androiddebugkey -storepass android -keypass android \
            -keyalg RSA -keysize 2048 -validity 10950 \
            -dname "CN=Android Debug, O=Android, C=US"
          echo "Created $keystore"
        fi
        apk="OrientationWallpaper-${finalAttrs.version}-debug.apk"
        ${buildTools}/apksigner sign --ks "$keystore" --ks-pass pass:android \
          --ks-key-alias androiddebugkey --v4-signing-enabled false \
          --out "$apk" "${finalAttrs.finalPackage}/$apk"
        echo "Wrote $PWD/$apk"
      '';
    };
  };

  meta = {
    description = "Android live wallpaper with one image for portrait and one for landscape";
    homepage = "https://github.com/jeremytieman/orientation-wallpaper";
    license = lib.licenses.mit;
    platforms = [ "x86_64-linux" ];
    sourceProvenance = with lib.sourceTypes; [
      fromSource
      binaryBytecode # Maven dependencies
    ];
  };
})
