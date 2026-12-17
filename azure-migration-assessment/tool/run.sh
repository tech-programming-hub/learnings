#!/bin/sh
# Same as run.bat for macOS/Linux.
javac -d out --source-path src src/assessor/Main.java && java -cp out assessor.Main input output
