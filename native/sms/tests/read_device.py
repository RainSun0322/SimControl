"""Temporary tmpfs deployment; shell checks and read-only module verification."""
from pathlib import Path
import argparse, base64, hashlib, json, shlex, subprocess, uuid

p=argparse.ArgumentParser();p.add_argument('--adb',default='C:/platform-tools/adb.exe');p.add_argument('--serial',default='44bb87a4');args=p.parse_args()
root=Path(__file__).resolve().parents[1]
out=root/'build'/('device-read-'+uuid.uuid4().hex);out.mkdir()
adb=[args.adb,'-s',args.serial];remote='/dev/ims-sms-test-'+uuid.uuid4().hex
def shell(cmd,check=True):
 # ADB shell v2 propagates the remote exit status; exec-out may report 0 even
 # when the helper rejects a command. All traffic in this test is text/base64.
 r=subprocess.run(adb+['shell','-T','su -c '+shlex.quote(cmd)],capture_output=True,timeout=120)
 with (out/'commands.jsonl').open('a',encoding='utf8') as f:f.write(json.dumps({'cmd':cmd,'exit':r.returncode,'stderr':r.stderr.decode('utf8','replace')})+'\n')
 if check and r.returncode:raise RuntimeError((cmd,r.returncode,r.stderr,r.stdout))
 return r
def put(name):
 data=(root/'module'/name).read_bytes()
 for start in range(0,len(data),4096):
  b64=base64.b64encode(data[start:start+4096]).decode()
  shell('umask 077; printf %s '+shlex.quote(b64)+' | base64 -d '+('> ' if start==0 else '>> ')+remote+'/'+name)
 assert shell('sha256sum '+remote+'/'+name).stdout.decode().split()[0]==hashlib.sha256(data).hexdigest()
 shell('chmod 700 '+remote+'/'+name)
state='cat /proc/sys/kernel/random/boot_id; settings get global airplane_mode_on; getprop gsm.sim.operator.numeric; getprop gsm.sim.state'
before=shell(state).stdout;(out/'state-before.txt').write_bytes(before)
assert any(l.startswith('tmpfs /dev tmpfs ') and 'noexec' not in l for l in shell('cat /proc/mounts').stdout.decode().splitlines())
shell('test ! -e '+remote+' && mkdir -m 700 '+remote+' && mkdir -m 700 '+remote+'/bin')
try:
 for name in ('bin/sms-flags','smsctl','action.sh','customize.sh','META-INF/com/google/android/update-binary'):
  if '/' in name and name!='bin/sms-flags':
   shell('mkdir -p '+remote+'/'+name.rsplit('/',1)[0])
  put(name)
  if name!='bin/sms-flags':shell('/system/bin/sh -n '+remote+'/'+name)
 help_result=shell(remote+'/smsctl help');(out/'help.txt').write_bytes(help_result.stdout)
 invalid=shell(remote+'/smsctl set 1 --master 2',False)
 assert invalid.returncode==2 and b'DCI_REGISTER' not in invalid.stdout
 result=shell(remote+'/smsctl read all',False);(out/'read.txt').write_bytes(result.stdout)
 print(result.stdout.decode('utf8','replace'))
 assert result.returncode==0 and b'DCI_RELEASE status=1001' in result.stdout and b'LSM_DEINIT status=1' in result.stdout
 assert b'WRITE_ATTEMPT' not in result.stdout and b'INVOKE_ACK' not in result.stdout
finally:
 # Exact UUID tmpfs tree created above, never a computed user filesystem path.
 assert remote.startswith('/dev/ims-sms-test-') and len(remote)==50
 shell('rm -rf '+remote)
 after=shell(state).stdout;(out/'state-after.txt').write_bytes(after)
 cleanup={'helper_removed':shell('test ! -e '+remote+' && echo absent').stdout.strip()==b'absent','boot_airplane_sims_unchanged':before==after,'module_installed':False,'device_writes_tested':False}
 (out/'cleanup.json').write_text(json.dumps(cleanup,indent=2),encoding='utf8')
 print(json.dumps(cleanup))
print('OUTPUT '+str(out))
