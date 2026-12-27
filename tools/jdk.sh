# For the other scripts: JDK 25 in $JDK (its bin folder) and $JAVA_HOME. $JDK if set, else the one tools/setup_build.py
# downloaded, else the usual Windows place.
if [ -z "$JDK" ]; then
  if [ -d "$PWD/libs-cp/jdk-25/bin" ]; then JDK="$PWD/libs-cp/jdk-25/bin"; else JDK="C:/Program Files/Java/jdk-25/bin"; fi
fi
export JAVA_HOME="$(dirname "$JDK")"
