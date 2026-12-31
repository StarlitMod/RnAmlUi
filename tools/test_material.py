import struct
import unittest
from material import mapping, renamer, resource_names


class RelocationTest(unittest.TestCase):
    names = mapping('com.example.mykotlin.Settings')

    def test_business_names(self):
        for value in (b'com.example.mykotlin.Settings', b'com.example.androidx.Home',
                      b'https://androidx.example.org/help', b'com/example/androidx/Home.class'):
            for sep in ('.', '/'):
                self.assertEqual(renamer(self.names, sep)(value), value)

    def test_descriptors(self):
        name = self.names['androidx'].encode()
        self.assertEqual(renamer(self.names, '/')(b'(ILandroidx/core/A;)[Landroidx/core/B;'),
                         b'(IL'+name+b'/core/A;)[L'+name+b'/core/B;')

    def test_string_pool(self):
        for utf8 in (True, False):
            for text in ('androidx.core.View', 'com.example.androidx.View'):
                def xml(s):
                    raw = (bytes([len(s)]*2)+s.encode()+b'\0' if utf8 else
                           struct.pack('<H',len(s))+s.encode('utf-16le')+b'\0\0')
                    size = 32+len(raw)
                    return struct.pack('<HHIHH7I',3,8,8+size,1,28,size,1,0,256 if utf8 else 0,32,0,0)+raw
                expected = self.names['androidx']+'.core.View' if text.startswith('androidx.') else text
                self.assertEqual(resource_names(xml(text), self.names), xml(expected))


if __name__ == '__main__':
    unittest.main()
