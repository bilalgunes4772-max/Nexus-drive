#!/usr/bin/env python3
"""Sign only verified CI output, without storing the signing bundle in source or artifacts."""
import os,sys,base64,json,tempfile,pathlib,subprocess,hashlib,re,shutil
bundle=os.environ.get("NEXUS_SIGNING_BUNDLE","").strip()
if not bundle:
    print("Signing secret not configured. No public OTA release will be created.")
    with open(os.environ["GITHUB_OUTPUT"],"a") as f:f.write("ready=false\n")
    sys.exit(0)
obj=json.loads(base64.b64decode(bundle,validate=True))
sdk=pathlib.Path(os.environ.get("ANDROID_HOME") or os.environ["ANDROID_SDK_ROOT"])/"build-tools/36.0.0"
out=pathlib.Path(os.environ["RUNNER_TEMP"])/"nexus-release";out.mkdir()
src=pathlib.Path(os.environ["RUNNER_TEMP"])/"nexus-apk/Nexus-Drive.apk"
apk=out/"Nexus-Drive.apk"
cert="675a110d3ed07fb59a579e7b13b4837238da1535a0bad4de7240de3b17ddbcdf"
with tempfile.TemporaryDirectory() as t:
    key=pathlib.Path(t)/"nexus.p12";key.write_bytes(base64.b64decode(obj["keystore"],validate=True));key.chmod(0o600)
    env=os.environ.copy();env.pop("NEXUS_SIGNING_BUNDLE",None);env["NEXUS_STORE_PASS"]=obj["password"]
    subprocess.run([str(sdk/"apksigner"),"sign","--ks",str(key),"--ks-key-alias","nexus","--ks-pass","env:NEXUS_STORE_PASS","--key-pass","env:NEXUS_STORE_PASS","--out",str(apk),str(src)],env=env,check=True)
    info=subprocess.check_output([str(sdk/"apksigner"),"verify","--verbose","--print-certs",str(apk)],text=True)
    digests=re.findall(r"Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)",info)
    assert [x.lower() for x in digests]==[cert],"Unexpected signing certificate"
n=int(os.environ["GITHUB_RUN_NUMBER"])
badging=subprocess.check_output([str(sdk/"aapt"),"dump","badging",str(apk)],text=True)
assert f"package: name='com.nexusdrive.receiver' versionCode='{10000+n}' versionName='5.0.{n}'" in badging
with apk.open("rb") as f: sha=hashlib.file_digest(f,"sha256").hexdigest()
manifest={"schema":1,"package":"com.nexusdrive.receiver","version_code":10000+n,"version_name":f"5.0.{n}","tag":f"v5.0.{n}","size":apk.stat().st_size,"sha256":sha,"certificate_sha256":cert}
(out/"nexus-update.json").write_text(json.dumps(manifest,separators=(",",":")))
shutil.copyfile(pathlib.Path(os.environ["RUNNER_TEMP"])/"nexus-receiver-source.tar.gz",out/"Nexus-Drive-source.tar.gz")
with open(os.environ["GITHUB_OUTPUT"],"a") as f:f.write("ready=true\n")
print("Verified signed Nexus APK and generated update manifest.")
