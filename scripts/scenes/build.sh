# build.sh LAB: compile the scene mod for the unobfuscated game (26.4.1) with the lab's libraries
set -e; here=$(cd "$(dirname "$0")" && pwd); S=$1; out=$S/build; rm -rf "$out"; mkdir -p "$out"
cp=$(python -c "import json,sys;print(';'.join(json.load(open(sys.argv[1]))['cp']))" $S/cp-26.4.1.json); mods=$(ls $S/mods-26.4.1/{iris,fabric-api}*.jar | tr '\n' ';')
javac --release 25 -proc:none -nowarn -cp "$cp;$mods" -d "$out" $(find "$here/mod" -name '*.java' | sed 's|^/\([a-z]\)/|\1:/|') 2>&1 | grep -v '^Note'|| true
cp $here/mod/*.json "$out/"; python - "$out" "$S/mods-26.4.1/scenes.jar" <<'Q'
import sys,zipfile,pathlib
o=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(sys.argv[2],'w') as z: [z.write(f,f.relative_to(o).as_posix()) for f in o.rglob('*') if f.is_file()]
Q
unzip -l "$S/mods-26.4.1/scenes.jar" | tail -8
