# Reads the SDK versions from android/settings.gradle.kts.
{ lib }:
let
  lines = lib.splitString "\n" (builtins.readFile ../android/settings.gradle.kts);

  matchLine =
    regex:
    lib.findSingle (match: match != null)
      (throw "No line in android/settings.gradle.kts matches '${regex}'")
      (throw "More than one line in android/settings.gradle.kts matches '${regex}'")
      (map (builtins.match "[[:space:]]*${regex}[[:space:]]*") lines);
  value = regex: builtins.head (matchLine regex);

  number = "([0-9]+)";
  version = ''"([0-9.]+)"'';

  compileSdk = matchLine "compileSdk [{] version = release[(]${number}[)]( [{] minorApiLevel = ${number} [}])? [}]";
in
{
  compileSdkVersion = builtins.head compileSdk;
  compileSdkMinorVersion = lib.defaultTo "0" (lib.last compileSdk);
  buildToolsVersion = value "buildToolsVersion = ${version}";
  minSdkVersion = value "minSdk = ${number}";
  ndkVersion = value "ndkVersion = ${version}";
}
