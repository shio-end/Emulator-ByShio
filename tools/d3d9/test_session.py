"""Headless protocol tests. No Wine launch, network, or write to actual games."""
import hashlib
import io
import json
import os
from pathlib import Path
import runpy
import struct
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

host = Path(__file__).resolve().parents[2] / 'app/src/main/assets/runtime/desktop.py'
desktop = runpy.run_path(str(host))
load = desktop['load_guest']
frames = desktop['D3DFrames']


class SessionTest(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.path = Path(tmp.name)
        self.game = self.path/'game'
        self.game.mkdir()
        self.exe = self.game/'main.exe'
        self.exe.write_bytes(b'MZ' + bytes(200))
        self.library = bytes(4096)

    def request(self, gpu, size=None):
        request = json.dumps(dict(app='library', gpu=gpu, path=self.exe.name, id='a'*64)).encode()
        data = struct.pack('>I',len(request)) + request
        if gpu:
            data += struct.pack('>I',size if size is not None else len(self.library)) + self.library
        with patch.dict(load.__globals__, Path=lambda p: self.game if p == '/game' else Path(p)):
            return load(io.BytesIO(data),self.path)

    def test_preserves_existing_libraries(self):
        for name in ('D3D9.DLL','d3d9.dll'):
            existing = self.game/name
            existing.write_bytes(b'game data')
            with self.assertRaises(ValueError):
                self.request(True)
            self.assertIsNone(self.request(False)[-1])
            self.assertEqual(existing.read_bytes(), b'game data')

    def test_rejects_out_of_bounds_and_short_reads(self):
        for n in (0,131073,0xffffffff):
            with self.assertRaises(ValueError):
                self.request(True,n)
        with self.assertRaises(EOFError):
            self.request(True,len(self.library)+1)

    def test_ephemeral_library_and_geometry_limit(self):
        original = hashlib.sha256(self.exe.read_bytes()).digest()
        payload = self.request(True)[-1]
        env = {'WINEDLLOVERRIDES':'mscoree,mshtml='}
        frame = frames(self.path,self.exe,payload,env)
        try:
            self.assertEqual((self.game/'d3d9.dll').read_bytes(),self.library)
            struct.pack_into('<II',frame.shared,0,1,1048577)
            with self.assertRaises(ValueError):
                frame.send(io.BytesIO(),33)
            struct.pack_into('<II',frame.shared,0,1,16)
            stream = io.BytesIO()
            frame.send(stream,33)
            self.assertEqual(stream.getvalue(),struct.pack('>i',16)+bytes(16))
            self.assertEqual(frame.shared[0],0)
        finally:
            frame.close()
        self.assertFalse(os.path.lexists(self.game/'d3d9.dll'))
        self.assertEqual(hashlib.sha256(self.exe.read_bytes()).digest(), original)

    def test_cleanup_leaves_foreign_links_alone(self):
        alias = self.game/'d3d9.dll'
        alias.symlink_to('/tmp/other/d3d9.dll')
        self.request(False)
        self.assertTrue(alias.is_symlink())
        alias.unlink()
        alias.symlink_to('/tmp/shio-abcdef_2/shio8-d3d9.dll')
        self.request(False)
        self.assertFalse(alias.is_symlink())


if __name__ == '__main__':
    unittest.main()
