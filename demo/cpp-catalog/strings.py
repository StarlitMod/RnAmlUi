"""将目录文案和共用的示例资源编译为 C++ 常量，不读取 Java 源码。"""
import json
from pathlib import Path
import sys
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parent

def quote(text):
    return json.dumps(text, ensure_ascii=False)

def labels(values):
    return '{' + ', '.join(map(quote, values)) + '}'

def generate(output):
    lines = ['#pragma once', '#include "RnAmlView.h"', 'namespace catalog::s {']
    categories = []
    for path in [root.parent/'aml/res/values/strings.xml', root/'catalog.xml']:
        for item in ET.parse(path).getroot():
            name = item.get('name')
            if name == 'delete':
                name = 'delete_action'
            if item.tag == 'string':
                lines.append(f'inline const std::string {name} = {quote(item.text)};')
            elif item.tag == 'string-array':
                lines.append(f'inline const rnui::Labels {name} = {labels(v.text for v in item)};')
            elif item.tag == 'category':
                samples = item.get('array') or labels(item.get('samples').split('|'))
                categories.append((item.get('id'), quote(item.get('title')), quote(item.text), samples))
    lines.extend(['enum Group { ' + ', '.join(row[0] for row in categories) + ' };',
                  'struct Category { Group id; std::string title, description; rnui::Labels samples; };',
                  'inline const Category items[] = {'])
    lines.extend('    {' + ', '.join(row) + '},' for row in categories)
    lines.extend(['};', '}'])
    output.write_text('\n'.join(lines)+'\n', encoding='utf-8')

if __name__ == '__main__':
    generate(Path(sys.argv[1]))
