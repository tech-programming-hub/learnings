@echo off
REM Compile and run without IntelliJ. Needs the JDK's bin folder on PATH (javac + java).
REM javac --source-path src  : compiles Main.java and every class it uses
REM java -cp out             : runs the compiled classes from the "out" folder
javac -d out --source-path src src\assessor\Main.java || exit /b 1
java -cp out assessor.Main input output
