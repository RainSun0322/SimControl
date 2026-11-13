"""Reproducible local build. Does not install or change device configuration."""
import argparse,subprocess,zipfile,hashlib,json,shutil,os
from pathlib import Path
R=Path(__file__).resolve().parent
p=argparse.ArgumentParser();p.add_argument('--output');p.add_argument('--tools',default=str(R.parents[1]/'work/android-build'));p.add_argument('--jdk');p.add_argument('--build-tools');p.add_argument('--sdk-jar');p.add_argument('--ks');p.add_argument('--work');p.add_argument('--skip-native',action='store_true');p.add_argument('--release',action='store_true');p.add_argument('--cc',default=str(Path(os.environ['APPDATA'])/'MingW64/bin/gcc.exe'));a=p.parse_args()
T=Path(a.tools).resolve();B=(Path(a.work).resolve() if a.work else T/'simcontrol-build');B.mkdir(parents=True,exist_ok=True)
J=Path(a.jdk).resolve() if a.jdk else T/'jdk/jdk-17.0.20.1+1/bin';bt=Path(a.build_tools).resolve() if a.build_tools else T/'tools/android-11';sdk=Path(a.sdk_jar).resolve() if a.sdk_jar else T/'platform34/android.jar';ndk=T/'ndk/toolchains/llvm/prebuilt/windows-x86_64';api=R/'libs/xposed-api-82.jar'
def run(args):
 r=subprocess.run([str(x) for x in args],capture_output=True,encoding='utf-8',errors='replace');print(r.stdout+r.stderr,flush=True)
 if r.returncode:raise RuntimeError('Build failed: '+str(args[0]))
 return r.stdout
for n in ['classes','dex','tests']:
 d=B/n
 if d.exists():shutil.rmtree(d)
 d.mkdir()
assets=R/'assets/native';assets.mkdir(exist_ok=True);native_test='skipped (prebuilt native assets)'
if not a.skip_native:
 for name,source,flags in [('ram0',R/'native/country/geo-country-reader.c',['-DTARGET_SLOT=0']),('ram1',R/'native/country/geo-country-reader.c',['-DTARGET_SLOT=1']),('efs',R/'native/country/efs-country-reader.c',[]),('sms-flags',R/'native/sms/backend.c',[])]:
  run([ndk/'bin/clang.exe','--target=aarch64-linux-android30','--sysroot='+str(ndk/'sysroot'),'-O2','-fPIE','-pie','-fstack-protector-strong','-Wl,-z,relro,-z,now',*flags,source,'-ldl','-o',assets/name])
 core=R/'native/sms/tests/test_core.c';test=B/'core-test.exe'
 run([a.cc,'-std=c11','-O2','-I'+str(R/'native/sms'),'-I'+str(core.parent),core,'-o',test]);native_test=run([test])
source=R/'src/io/github/wificalling/simcontrol'
pure=['CountryPolicy','CallRepairPolicy','CountrySnapshot','SmsModel','Policy','IpAddress','RecoveryState','IconPolicy','CellStatus','StatusComparison','SmsActivation','ImsServiceStatus','ReportedProcess','WifiReconnectPolicy','NetworkSwitchState']
tests=list((R/'tests').glob('*.java'))
run([J/'javac.exe','--release','8','-encoding','UTF-8','-d',B/'tests',*[source/(n+'.java') for n in pure],*tests])
java_tests={}
for f in tests:java_tests[f.stem]=run([J/'java.exe','-ea','-cp',B/'tests','io.github.wificalling.simcontrol.'+f.stem])
run([bt/'aapt2.exe','compile','--dir',R/'res','-o',B/'resources.zip'])
run([bt/'aapt2.exe','link','-o',B/'base.apk','-I',sdk,'--manifest',R/'AndroidManifest.xml','-A',R/'assets',B/'resources.zip'])
run([J/'javac.exe','-J-Duser.language=en','-J-Dfile.encoding=UTF-8','-source','8','-target','8','-encoding','UTF-8','-cp',str(sdk)+';'+str(api),'-d',B/'classes',*list((R/'src').rglob('*.java'))])
run([J/'java.exe','-cp',bt/'lib/d8.jar','com.android.tools.r8.D8',*(['--release'] if a.release else []),'--min-api','30','--lib',sdk,'--classpath',api,'--output',B/'dex',*list((B/'classes').rglob('*.class'))])
with zipfile.ZipFile(B/'base.apk','a') as z:z.write(B/'dex/classes.dex','classes.dex')
run([bt/'zipalign.exe','-f','4',B/'base.apk',B/'aligned.apk'])
apk=Path(a.output).resolve() if a.output else R.parent/'SimControl.apk';key=Path(a.ks).resolve() if a.ks else T/'module-build/local-debug.jks'
run([J/'java.exe','-jar',bt/'lib/apksigner.jar','sign','--ks',key,'--ks-pass','pass:android','--key-pass','pass:android','--out',apk,B/'aligned.apk'])
sig=run([J/'java.exe','-jar',bt/'lib/apksigner.jar','verify','--verbose',apk]);run([bt/'zipalign.exe','-c','4',apk]);run([bt/'aapt.exe','dump','badging',apk])
with zipfile.ZipFile(apk) as z:
 assert z.testzip() is None
 assert z.read('assets/xposed_init').decode().strip()=='io.github.wificalling.simcontrol.HookEntry'
 for f in assets.iterdir():assert z.read('assets/native/'+f.name)==f.read_bytes()
report={'apk':str(apk),'sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),'native':{f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in assets.iterdir()},'tests':java_tests,'native_test':native_test,'signature':sig,'device_validation':'pending installation, hook reload and on-device registration verification','release_ready':False,'activation_mode':'start_wfc_then_verify_country_and_ims_then_reconnect_wifi_once'}
(R/'build-report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2),encoding='utf-8');print('APK:',apk)
