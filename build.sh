#!/bin/sh
# Builds and checks the 1.12.2 jar with the JDKs kept in the project folder.
cd "$(dirname "$0")/forge-1.12.2" || exit 1
JAVA_HOME="$(cygpath -w "$(ls -d "$PWD"/../../../.jdk/jdk-25*)")" GRADLE_USER_HOME="$(cygpath -w "$PWD/../.gradle/home")" ../gradlew -p . --priority low --max-workers=3 build "$@"
