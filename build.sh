#!/bin/sh
set -eu
cd "$(dirname "$0")"
tools=${RELAY_TOOLS:-../work/dev}
java=${RELAY_JAVA:-"$tools/jre/Contents/Home/bin/java"}
if [ ! -x "$java" ]; then java=java; fi
mkdir -p build/classes build/dex build/tests build/api
ecj_compile() {
    "$java" -jar "$tools/ecj.jar" -proc:none -source 1.8 -target 1.8 -encoding UTF-8 "$@"
}
ecj_compile -d build/api stub/android/bluetooth/*.java
ecj_compile -d build/classes -cp build/api src/*.java shared/zak/relay/*.java
if [ -f test/RulesTest.java ]; then
    ecj_compile -d build/tests -cp build/classes:build/api test/RulesTest.java
    "$java" -cp build/classes:build/api:build/tests RulesTest
fi
"$java" -cp "$tools/r8.jar" com.android.tools.r8.D8 --min-api 33 --classpath build/api --output build/dex build/classes/*.class build/classes/zak/relay/*.class
python3 - <<'PY'
from zipfile import ZipFile,ZipInfo,ZIP_DEFLATED
with ZipFile('module/link.jar','w') as out:out.writestr(ZipInfo('classes.dex'),open('build/dex/classes.dex','rb').read(),compress_type=ZIP_DEFLATED)
PY
