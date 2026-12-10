"""Disassemble JVMTI bytecode/constant-pool captures without loading reconstructed classes.

These diagnostic class files omit exception/debug tables and are NEVER JVM inputs.
This tool does not update a hook manifest: review control flow before approving a
runtime hash, including cancellation returns and the post-upload invoke target.
"""
import argparse
from pathlib import Path
import struct
import subprocess

from build import JDK


def disassemble(log):
    pools = {}
    methods = {}
    for line in log.read_text().splitlines():
        fields = line.split()
        if fields[:1] == ['CONSTANTPOOL']:
            pools[fields[1]] = (int(fields[2]), bytes.fromhex(fields[3]))
        elif fields[:1] == ['BYTECODE']:
            methods.setdefault(fields[1], []).append(fields[2:])
    output = log.parent / 'runtime-review'
    output.mkdir(exist_ok=True)
    for owner, entries in methods.items():
        count, cp = pools[owner]
        strings, classes = {}, {}
        pos, index = 0, 1
        while index < count:
            tag = cp[pos]; pos += 1
            if tag == 1:
                size = struct.unpack_from('>H', cp, pos)[0]; pos += 2
                strings[index] = cp[pos:pos + size].decode('utf-8', errors='replace'); pos += size
            elif tag == 7:
                classes[index] = struct.unpack_from('>H', cp, pos)[0]; pos += 2
            elif tag in (8, 16, 19, 20): pos += 2
            elif tag in (3, 4, 9, 10, 11, 12, 17, 18): pos += 4
            elif tag in (5, 6): pos += 8; index += 1
            elif tag == 15: pos += 3
            else: raise ValueError(f'Unknown constant-pool tag {tag}')
            index += 1
        utf8 = {text: index for index, text in strings.items()}
        if 'Code' not in utf8:
            utf8['Code'] = count; count += 1; cp += b'\x01\x00\x04Code'
        this_class = next(i for i, name in classes.items() if strings[name] == owner[1:-1])
        super_class = next((i for i, name in classes.items() if strings[name] == 'java/lang/Object'), None)
        if super_class is None:
            if 'java/lang/Object' not in utf8:
                utf8['java/lang/Object'] = count
                count += 1
                cp += b'\x01\x00\x10java/lang/Object'
            super_class = count
            count += 1
            cp += struct.pack('>BH', 7, utf8['java/lang/Object'])
        data = struct.pack('>IHHH', 0xCAFEBABE, 0, 65, count) + cp
        data += struct.pack('>HHHHHH', 1, this_class, super_class, 0, 0, len(entries))
        for name, desc, digest, hexcode in entries:
            code = bytes.fromhex(hexcode)
            body = struct.pack('>HHI', 128, 128, len(code)) + code + b'\0\0\0\0'
            data += struct.pack('>HHHHHI', 1, utf8[name], utf8[desc], 1, utf8['Code'], len(body)) + body
        data += b'\0\0'
        file = output / (owner[1:-1].replace('/', '_') + '.class')
        file.write_bytes(data)
        result = subprocess.check_output([str(JDK / 'bin/javap.exe'), '-p', '-c', '-s', str(file)], text=True)
        file.with_suffix('.txt').write_text(result)
        print(file.with_suffix('.txt'))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('agent_log', type=Path)
    disassemble(parser.parse_args().agent_log)
