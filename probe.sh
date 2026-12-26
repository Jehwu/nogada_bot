#!/bin/bash
echo "== modmenu"; curl -s https://maven.terraformersmc.com/com/terraformersmc/modmenu/maven-metadata.xml | grep -oE '<version>[^<]+' | tail -8
./gradlew compileClientJava 2>&1 | tail -15
CP=$(find ~/.gradle/caches .gradle -name '*.jar' | grep -iE 'minecraft|mojang|joml|brigadier|fastutil|datafixer|authlib' | tr '\n' ':')
find ~/.gradle/caches .gradle -name '*minecraft*.jar' | head
while read c; do echo "=== $c"; javap -protected -cp "$CP" "$c" 2>&1 | sed 's/net\.minecraft\.//g;s/java\.lang\.//g'; done < classes.txt
