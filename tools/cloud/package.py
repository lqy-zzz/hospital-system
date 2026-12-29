"""从仓库根目录打包已验证的 SmartHIS 程序。只收录运行文件。"""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[2]
output = root / '.tools.local' / 'SmartHIS-cloud.zip'
output.parent.mkdir(exist_ok=True)
jar, = (root / 'backend/target').glob('smarthis-*.jar')
runtime = [
    'tools/cloud/start.mjs', 'tools/cloud/README.md',
    'tools/team-lan/gateway.mjs', 'tools/team-lan/invite.html',
    'frontend/dist/index.html',
]
files = {name: root / name for name in runtime}
files['backend/smarthis.jar'] = jar
for asset in sorted((root / 'frontend/dist/assets').iterdir()):
    if asset.suffix in {'.js', '.css', '.jpg', '.svg', '.png', '.woff2'}:
        files[asset.relative_to(root).as_posix()] = asset
assert all(p.is_file() for p in files.values())
assert any(name.endswith('.js') for name in files)
with ZipFile(output, 'w', ZIP_DEFLATED) as package:
    for name, source in files.items():
        package.write(source, name)
print(output)
