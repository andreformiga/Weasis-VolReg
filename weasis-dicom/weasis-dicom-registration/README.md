# DICOM volume registration

This optional OSGi bundle adds a 3D rigid registration tool to the DICOM 2D and MPR viewers.
It estimates a six degrees of freedom transform between a fixed and a moving series with SimpleITK (Mattes mutual information, multiresolution pyramid) and applies it to the fusion and reconstruction pipeline of `weasis-dicom-viewer2d`.

## Conventions

- The transform is a homogeneous 4x4 matrix stored row-major, in the DICOM patient coordinate system (LPS, mm).
- `fixedToMovingLps4x4` maps a point of the fixed volume into the moving volume, which is what backward resampling needs.
- `movingToFixedLps4x4` is its analytic inverse.

## Registering from the toolbar

The synchronization button of the "3D registration (SimpleITK)" toolbar starts the selection.
The first view clicked gives the fixed series, the second one the series registered onto it, and the registration then runs in the side panel.

## Build on Windows x64

The bundle embeds the Windows x64 JNI library of the official [SimpleITK 2.4.0 Java package](https://github.com/SimpleITK/SimpleITK/releases/tag/v2.4.0).
The module is only part of the reactor with the `volume-registration` profile, because the SimpleITK JAR is not on Maven Central.

With JDK 25 or newer and Maven 3.8.1 or newer, from the repository root in a Bash shell such as Git Bash:

```bash
weasis-dicom/weasis-dicom-registration/scripts/fetch-simpleitk-win64.sh
mvn -B -ntp -Pvolume-registration -pl weasis-dicom/weasis-dicom-registration -am install -DskipTests
```

The script downloads the package, checks its SHA-256, installs the JAR in the local Maven repository and unpacks `SimpleITKJava.dll` to `target/simpleitk/`, the default value of the `simpleitk.native` property.

## Run in a development launcher

Use `conf/registration-plugin.json` as the `felix.extended.config.properties` URI of the launcher.
It starts the installed bundle through the configured Maven repository and the `app.version` JVM property.
The installer pipeline does not include the bundle yet.

## Status

- The bundle builds and packages on Linux with the Windows DLL; unit tests cover the parameters and the matrix helpers.
- Loading the library in Felix and registering real series on Windows has not been verified yet.
- Only Windows x64 is packaged.
