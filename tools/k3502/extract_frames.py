#!/usr/bin/env python3
"""Extract the serial frames of a Carbone K3502 from a logcat capture of its stock app.

The stock app (com.kitchenidea.k31) logs every frame it writes ("SerialPort Cmd onDataSent: [..]")
and every frame it reads ("SerialPort onDataReceived: [..]") as signed decimal bytes. This keeps
only those frames and writes one TSV row per frame: time, TX or RX, hex bytes. Nothing else of
the log (accounts, cloud keys) is copied.

Usage: python extract_frames.py capture.log out.tsv.gz
"""
import gzip
import re
import sys

LINE = re.compile(r'^\d\d-\d\d (\d\d:\d\d:\d\d\.\d{3}) .*?SerialPort (?:Cmd )?(onDataSent|onDataReceived): \[([-0-9, ]+)\]')


def main(src, dst):
    rows = 0
    with open(src, encoding='utf-8', errors='replace') as f, gzip.open(dst, 'wt', encoding='ascii', newline='\n') as out:
        for line in f:
            m = LINE.match(line)
            if not m:
                continue
            data = bytes(int(x) & 0xFF for x in m.group(3).split(','))
            if data[:2] != b'\xa5\x5a':
                continue
            way = 'TX' if m.group(2) == 'onDataSent' else 'RX'
            out.write('%s\t%s\t%s\n' % (m.group(1), way, data.hex(' ').upper()))
            rows += 1
    print(dst, rows)


if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
