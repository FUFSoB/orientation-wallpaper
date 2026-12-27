{
  description = "Orientation Wallpaper, an Android live wallpaper";

  inputs.nixpkgs.url = "github:NixOS/nixpkgs/nixos-unstable";

  outputs =
    { self, nixpkgs }:
    let
      # Google publishes the Android build tools for Linux on x86_64 only.
      system = "x86_64-linux";
      pkgs = import nixpkgs {
        inherit system;
        config = {
          allowUnfree = true;
          # Building with this flake accepts https://developer.android.com/studio/terms
          android_sdk.accept_license = true;
        };
      };
      app = pkgs.callPackage ./nix/package.nix { };
    in
    {
      packages.${system} = {
        # Debug APK, signed with a key that is thrown away after the build.
        default = app;
        # Re-locks the Gradle dependencies: nix run .#update-deps
        update-deps = app.mitmCache.updateScript;
      };

      # `nix run` writes the APK to the current directory, signed with your own debug key.
      apps.${system}.default = {
        type = "app";
        program = pkgs.lib.getExe app.signLocally;
        meta.description = "Build the debug APK and sign it with ~/.android/debug.keystore";
      };

      checks.${system} = {
        inherit app;
        inherit (app) lint;
      };

      devShells.${system}.default = pkgs.mkShell {
        packages = [ app.jdk ];
        JAVA_HOME = app.jdk.home;
        ANDROID_HOME = app.androidHome;
        # The aapt2 that Gradle downloads from Maven does not run on NixOS.
        GRADLE_OPTS = "-Dorg.gradle.project.android.aapt2FromMavenOverride=${app.aapt2}";
      };

      formatter.${system} = pkgs.nixfmt;
    };
}
