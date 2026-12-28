"""Prepare a temporary delta between two published MPPs for local release testing."""
import hashlib,subprocess
from pathlib import Path
for v, filename, expected in [
 ('2.0.6','anchor.mpp','89d63525a89d04e584ecfbf4f605b4d65fe0a9aa8e7b2fc081b62de84a304458'),
 ('2.0.24','previous.mpp','4f91a209bfbb6b68d8f8ff5b131fb5fc03c6aa273ca261cde9ec6e08ed99b898')]:
    url=f'https://github.com/hiro191u3n2/hiro-morphe-patches/releases/download/hiro-swiftkey-v{v}/Hiro_SwiftKey_Patches_v{v}.mpp'
    subprocess.run(['curl','-fsSL','--retry','3',url,'-o',filename],check=True)
    with open(filename,'rb') as f:
        assert hashlib.file_digest(f,'sha256').hexdigest() == expected
subprocess.run(['zstd','--long=30','-4','--patch-from=anchor.mpp','previous.mpp','-o','baseline.zst'],check=True)
with open('baseline.zst','rb') as f: print('Checked baseline delta',hashlib.file_digest(f,'sha256').hexdigest())
