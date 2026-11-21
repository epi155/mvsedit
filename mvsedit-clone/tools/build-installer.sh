#!/bin/sh
# Build the application jar and the generalized installer jar.
set -e
cd "$(dirname "$0")/.."
mvn -q -pl mvsedit-clone -am package
mvn -q -pl mvsedit-installer -am package
echo "Built: mvsedit-installer/target/install-mvsedit-1.0.0-B2-SNAPSHOT.jar"
