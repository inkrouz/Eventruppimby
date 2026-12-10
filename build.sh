#!/bin/sh
set -e
[ -f core.jar ] || curl -sL -o core.jar https://github.com/inkrouz/Ruppim/releases/download/build-stable/Ruppim-1.6.10.jar
rm -rf out && mkdir out
javac -nowarn -encoding utf8 --release 21 -cp core.jar -d out src/main/java/ru/events/*.java
cp src/main/resources/* out/
jar cf EventsPlugin.jar -C out .
