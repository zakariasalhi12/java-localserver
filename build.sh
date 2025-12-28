#!/bin/bash
set -e

mkdir -p out

# Find all java files
find src -name "*.java" > sources.txt

# Compile
javac -d out @sources.txt

# Run
java -cp out Main
