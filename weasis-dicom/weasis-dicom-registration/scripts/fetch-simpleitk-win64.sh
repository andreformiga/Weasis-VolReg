#!/usr/bin/env bash
# Downloads the official SimpleITK 2.4.0 Java package for Windows x64, verifies its SHA-256,
# installs the JAR in the local Maven repository and unpacks SimpleITKJava.dll for the bundle.
# Runs in Git Bash on Windows or in a Linux or macOS shell, with a JDK and Maven on the PATH.
set -euo pipefail

VERSION=2.4.0
NAME="SimpleITK-${VERSION}-Java-win64"
URL="https://github.com/SimpleITK/SimpleITK/releases/download/v${VERSION}/${NAME}.zip"
SHA256=1b01c7efd880e573e828ead8e44e9a17c47d94b0ef624558e0b2e844c32ba68b

MODULE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUT="${MODULE_DIR}/target/simpleitk"
mkdir -p "${OUT}"

curl -fL --retry 3 -o "${OUT}/${NAME}.zip" "${URL}"
echo "${SHA256}  ${OUT}/${NAME}.zip" | sha256sum -c -

(cd "${OUT}" && jar xf "${NAME}.zip")
cp "${OUT}/${NAME}/SimpleITKJava.dll" "${OUT}/SimpleITKJava.dll"

mvn -B -ntp -N install:install-file \
  "-Dfile=${OUT}/${NAME}/simpleitk-${VERSION}.jar" \
  -DgroupId=org.itk.simple -DartifactId=simpleitk -Dversion="${VERSION}" -Dpackaging=jar

echo "SimpleITK ${VERSION} ready: ${OUT}/SimpleITKJava.dll"
