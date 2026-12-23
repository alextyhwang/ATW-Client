"""lab.py start|run|stop: the picture game. run takes a file with steps, or steps split by ';'.

SCENES_LAB is the folder with cp-26.4.1.json, mods-26.4.1, packs and the shared game files; AGENT_DESKTOP the script for hidden desktops."""
import hashlib,json,os,shutil,socket,subprocess,sys,time,uuid
from pathlib import Path
S=Path(os.environ['SCENES_LAB']); T=S.parent; A=os.environ['AGENT_DESKTOP']; G=S/'game'; L=S/'logs'; TURN=T/'lab/TURN'; V='26.4.1'
LOG=L/'out.log'; STEPS=L/'steps.txt'
def text(): return LOG.read_text('utf-8','replace') if LOG.exists() else ''
def busy():
    """How many games run: the client itself, or a Java with a game's arguments (build helpers don't count)."""
    ask="(Get-CimInstance Win32_Process -Filter \"Name='ATW Client.exe' or Name='java.exe' or Name='javaw.exe'\" | ? { $_.Name -eq 'ATW Client.exe' -or $_.CommandLine -match 'args\\.txt|--gameDir' } | measure).Count"
    return int(subprocess.check_output(['powershell','-NoProfile','-c',ask],text=True).strip() or 0)
def turn(limit):
    """Takes the turn as soon as it is free, then lets a game that is still closing go."""
    end=time.time()+limit
    while True:
        try: TURN.mkdir(); break
        except FileExistsError:
            if time.time()>end: sys.exit('the turn belongs to '+((TURN/'who').read_text().strip() if (TURN/'who').exists() else '?'))
            time.sleep(1.5)
    (TURN/'who').write_text('scenes')
    for _ in range(20):
        if not busy(): return
        time.sleep(3)
    (TURN/'who').unlink(); TURN.rmdir(); sys.exit('a game runs outside the turns')
def start():
    turn(float(sys.argv[2]) if len(sys.argv)>2 else 0)
    for p in (G/'mods',G/'shaderpacks',G/'config',L,S/'home',S/'tmp',S/'shots'): p.mkdir(parents=True,exist_ok=True)
    for f in (G/'mods').glob('*.jar'): f.unlink()
    for f in (S/f'mods-{V}').glob('*.jar'): shutil.copy2(f,G/'mods')
    for f in (S/'packs').glob('*.zip'):
        if not (G/'shaderpacks'/f.name).exists(): shutil.copy2(f,G/'shaderpacks')
    (G/'options.txt').write_text('soundCategory_master:0.0\nsoundCategory_music:0.0\ntutorialStep:none\nonboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\npauseOnLostFocus:false\nfullscreen:false\nmaxFps:260\nenableVsync:false\nguiScale:3\ninactivityFpsLimit:"minimized"\npreferredGraphicsBackend:"opengl"\nrenderDistance:24\nsimulationDistance:6\nentityDistanceScaling:3.0\nentityShadows:true\nparticles:0\nao:true\nmaxAnisotropyBit:4\ntextureFiltering:2\nmipmapLevels:4\nbiomeBlendRadius:5\ncloudRange:128\nchunkSectionFadeInTime:0.0\nimprovedTransparency:true\nbobView:false\nautosaveInterval:0\n')
    (G/'servers.dat').write_bytes(b'\x0a\x00\x00\x09\x00\x07servers\x0a\x00\x00\x00\x00\x00')
    # Nothing outside is reachable from this game.
    (L/'hosts.txt').write_text('127.0.0.1 localhost\n127.0.0.1 '+socket.gethostname()+'\n')
    d=json.loads((S/f'cp-{V}.json').read_text()); STEPS.unlink(missing_ok=True); LOG.unlink(missing_ok=True)
    n=S/'natives'; [ (n/x).mkdir(parents=True,exist_ok=True) for x in ('java','jna','lwjgl','netty') ]
    args=['-Xmx8g','-XX:+UseZGC','-XX:StackShadowPages=32','--enable-native-access=ALL-UNNAMED','--add-exports','java.base/jdk.internal.misc=ALL-UNNAMED',f'-Djava.library.path={n/"java"}',f'-Djna.tmpdir={n/"jna"}',f'-Dorg.lwjgl.system.SharedLibraryExtractPath={n/"lwjgl"}',f'-Dio.netty.native.workdir={n/"netty"}',
      f'-Duser.home={S/"home"}',f'-Djava.io.tmpdir={S/"tmp"}',f'-Djdk.net.hosts.file={L/"hosts.txt"}',f'-Dscenes.steps={STEPS}',f'-Dscenes.shots={S/"shots"}','-cp',';'.join(d['cp']),d['main'],
      '--version',V,'--username','Scenes','--uuid',hashlib.md5(b'OfflinePlayer:Scenes').hexdigest(),'--accessToken','0','--versionType','release','--gameDir',str(G),'--assetsDir',str(T/'lab/lunar/shared/assets'),'--assetIndex',d['index'],'--width','1280','--height','720']
    q=lambda s:'"'+str(s).replace('\\','\\\\').replace('"','\\"')+'"'
    (L/'args.txt').write_text('\n'.join(map(q,args)))
    env=dict(USERPROFILE=S/'home',APPDATA=S/'home',LOCALAPPDATA=S/'home',TEMP=S/'tmp',TMP=S/'tmp',ALSOFT_DRIVERS='null',DISABLE_VULKAN_OBS_CAPTURE='1')
    (L/'run.cmd').write_text('@echo off\n'+''.join(f'set "{k}={v}"\n' for k,v in env.items())+''.join(f'set {k}=\n' for k in('JAVA_TOOL_OPTIONS','_JAVA_OPTIONS','JDK_JAVA_OPTIONS'))+f'cd /d "{G}"\n"{T/"jre/25/bin/java.exe"}" "@{L/"args.txt"}" > "{LOG}" 2>&1\necho EXIT %errorlevel% >> "{LOG}"\n')
    n=json.loads(subprocess.check_output(['python',A,'open','--label','ATW scenes']))['name']; (L/'desk').write_text(n)
    subprocess.check_output(['python',A,'launch','--desktop',n,'--cwd',str(L),'--',str(L/'run.cmd')])
    for _ in range(120):
        time.sleep(.5); t=text()
        if 'EXIT ' in t or 'Sound engine started' in t or 'Created: ' in t and '[SCENE] ready' in t: break
    print('\n'.join(l[:220] for l in text().splitlines() if any(k in l for k in ('[SCENE]','ERROR','Exception','EXIT','OpenGL','GL_','Vulkan','backend'))) or text()[-1500:])
def run(what,limit):
    steps=Path(what).read_text('utf-8').replace('LAB/',S.as_posix()+'/').splitlines() if len(what)<250 and Path(what).is_file() else what.split(';')
    m=uuid.uuid4().hex[:8]; begin=len(text()); p=L/'steps.part'; p.write_text('\n'.join(s.strip() for s in steps)+f'\nsay MARK {m}\n','utf-8'); p.replace(STEPS); end=time.time()+limit; t=''
    while time.time()<end:
        time.sleep(.25); t=text()[begin:]
        if 'MARK '+m in t or '\nEXIT' in t: break
    for l in t.splitlines():
        if 'MARK' not in l and any(k in l for k in ('[SCENE]','[Server thread','EXIT','ERROR','Caused by')) and 'Saving chunks' not in l: print('  ',l.split('INFO]')[-1].strip()[:330])
    if 'MARK '+m not in t: sys.exit('!! '+('the game ended' if '\nEXIT' in t else 'not done after %d s'%limit))
def stop():
    if (L/'desk').exists():
        try: run('quit',8)
        except SystemExit: pass
        for _ in range(30):
            if '\nEXIT' in text(): break
            time.sleep(.5)
        subprocess.run(['python',A,'close',(L/'desk').read_text()],stdout=subprocess.DEVNULL); (L/'desk').unlink()
    if TURN.exists() and (TURN/'who').exists() and (TURN/'who').read_text()=='scenes': (TURN/'who').unlink(); TURN.rmdir()
    print('stopped, turn given back')
c=sys.argv[1]
if c=='start': start()
elif c=='run': run(sys.argv[2],float(sys.argv[3]) if len(sys.argv)>3 else 90)
else: stop()
