#!/usr/bin/env python3
"""Self-authored, NOT independent Linux SOFTWARE fixture runner (RHC v1.0.1).

Runs fresh production-native/SDK/Room/UI actors over an already completed synthetic
RUI fixture. Preserve the original root AND software keys before invocation. The
readmitted stage performs its specified real synthetic device withdrawal; other
stages must follow in order. No original data is reset, repaired or deleted.

Every actor has one interface in a separate disposable namespace. Actual SDK LAN
self/hairpin guards stay enabled. No installed/hardware acceptance is implied.
"""
import argparse,subprocess,time,os,json
from pathlib import Path
p=argparse.ArgumentParser()
for name in ["java","classpath","mapping","root","evidence","stage"]:p.add_argument("--"+name,required=True)
a=p.parse_args()
evidence=Path(a.evidence)
if evidence.exists():p.error("evidence directory must be new; preserve previous results")
out=evidence.parent;out.mkdir(parents=True,exist_ok=True)
if any(out.glob(a.stage+"-*.log")) or (out/(a.stage+"-process-exits.json")).exists():
    p.error("stage output already exists; use a new evidence directory and parent")
roles=["master","client1","client2"] if a.stage in ["readmitted","withdrawn"] else ["master"]
keepers={};workers={};handles=[];created=[];own_ns=os.stat("/proc/self/ns/net").st_ino
suffix=str(os.getpid())[-6:]
def command(*args):
    x=subprocess.run(args,capture_output=True,text=True)
    if x.returncode:raise RuntimeError("network command failed: "+" ".join(args)+"; "+x.stderr)
def net(role,*args):command("nsenter","--target",str(keepers[role].pid),"--net","--",*args)
try:
    for role in ["switch"]+roles:
        log=(out/(a.stage+"-keeper-"+role+".log")).open("w");handles.append(log)
        child=subprocess.Popen(["unshare","--net","--","sleep","660"],stdout=log,stderr=subprocess.STDOUT);keepers[role]=child
        limit=time.monotonic()+3
        while os.stat("/proc/"+str(child.pid)+"/ns/net").st_ino==own_ns:
            if child.poll() is not None or time.monotonic()>limit:raise RuntimeError("network namespace unavailable: "+role)
            time.sleep(.01)
        net(role,"ip","link","set","lo","up")
    net("switch","ip","link","add","br0","type","bridge");net("switch","ip","link","set","br0","up")
    for i,role in enumerate(roles):
        left="rs"+str(i)+suffix;right="ra"+str(i)+suffix
        command("ip","link","add",left,"type","veth","peer","name",right);created.extend([left,right])
        command("ip","link","set",left,"netns",str(keepers["switch"].pid))
        command("ip","link","set",right,"netns",str(keepers[role].pid))
        net("switch","ip","link","set",left,"master","br0");net("switch","ip","link","set",left,"up")
        net(role,"ip","link","set",right,"name","lan0")
        address={"master":"10.203.16.1","client1":"10.203.16.2","client2":"10.203.16.3"}[role]
        net(role,"ip","address","add",address+"/24","dev","lan0");net(role,"ip","link","set","lan0","up")
    for role in roles:
        log=(out/(a.stage+"-"+role+".log")).open("w");handles.append(log)
        args=["nsenter","--target",str(keepers[role].pid),"--net","--",a.java,"-Xmx256m","-XX:ActiveProcessorCount=2","-Djava.io.tmpdir=/var/tmp","-Dukkera.lan.paymentSupporting=true","-Dukkera.lan.deviceReadmissionSupporting=true","-cp",a.classpath,"com.ukkera.pos.database.LanDeviceTrustColdSupporting",a.mapping,a.root,a.evidence,a.stage,role]
        env=dict(os.environ,POS_DISPOSABLE_TCP_NAMESPACE="true")
        workers[role]=subprocess.Popen(args,stdout=log,stderr=subprocess.STDOUT,env=env)
    limit=time.monotonic()+640
    while not all(x.poll() is not None for x in workers.values()):
        if time.monotonic()>limit:raise RuntimeError("bounded RHC process harness deadline")
        time.sleep(.2)
    exits={role:x.returncode for role,x in workers.items()}
    (out/(a.stage+"-process-exits.json")).write_text(json.dumps(exits,indent=2)+"\n")
    for log in handles:log.flush()
    print("RHC actual separate-process stage",a.stage,"exits",exits,flush=True)
    for role in roles:
        lines=(out/(a.stage+"-"+role+".log")).read_text(errors="replace").splitlines()
        for line in lines:
            if line.startswith("RHC "):print(role+": "+line,flush=True)
    if any(code!=0 for code in exits.values()):raise RuntimeError("RHC actor failed; all original data/evidence retained")
finally:
    for child in list(workers.values())+list(keepers.values()):
        if child.poll() is None:child.terminate()
    for child in list(workers.values())+list(keepers.values()):
        try:child.wait(timeout=10)
        except subprocess.TimeoutExpired:child.kill();child.wait()
    for name in created:
        subprocess.run(["ip","link","del",name],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
    for log in handles:log.close()
