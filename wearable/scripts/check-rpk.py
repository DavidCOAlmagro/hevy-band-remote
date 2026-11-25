from pathlib import Path
from zipfile import ZipFile


def main():
    packages = sorted(Path('dist').glob('*.rpk'))
    if len(packages) != 1:
        raise SystemExit(f'Expected one RPK in dist, found {len(packages)}')

    package = packages[0]
    with ZipFile(package) as archive:
        entries = archive.infolist()
        bytecode = [entry for entry in entries if entry.filename.endswith('.jsc')]
        if not bytecode or any(entry.file_size == 0 for entry in bytecode):
            raise SystemExit('Expected nonempty .jsc files in the RPK')
        if any(entry.filename.endswith('.js') for entry in entries):
            raise SystemExit('Unexpected uncompiled .js in the RPK')
        print(f'RPK verified: {package.name}, {len(bytecode)} .jsc files, 0 .js files')


if __name__ == '__main__':
    main()
