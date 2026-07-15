#!/bin/sh
# Maven Wrapper startup script
SAVED="`pwd`"
cd "`dirname "$0"`" > /dev/null
APP_HOME="`pwd -P`"
cd "$SAVED" > /dev/null

if [ -n "$JAVA_HOME" ]; then
  JAVACMD="$JAVA_HOME/bin/java"
else
  JAVACMD="java"
fi

exec "$JAVACMD" \
  -classpath "$APP_HOME/.mvn/wrapper/maven-wrapper.jar" \
  "-Dmaven.multiModuleProjectDirectory=$APP_HOME" \
  org.apache.maven.wrapper.MavenWrapperMain \
  "$@"
