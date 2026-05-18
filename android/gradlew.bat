@rem Gradle wrapper batch script for SponsrReader
@echo off
set JAVA_HOME=c:\Program Files\Java\jdk-22
set ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk
set CLASSPATH=%CLASSPATH%;%~dp0gradle\wrapper\gradle-wrapper.jar
"%JAVA_HOME%\bin\java.exe" -Dorg.gradle.appname=gradlew -classpath "%~dp0gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
