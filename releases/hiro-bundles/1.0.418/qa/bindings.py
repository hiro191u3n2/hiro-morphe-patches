import re, subprocess,zipfile
from pathlib import Path
rows=[]
for apk, code in map(str.split,Path('prevwork/supported.tsv').read_text().splitlines()):
 def probe(key):
  return subprocess.check_output(['tc/jdk/bin/java','-Xmx520m','-cp','build:tc/morphe.jar','Probe',f'tc/{apk}.apk',key,'refs'],text=True)
 raw=probe('ChatMessageCommonViewData(chatId=')
 owner=re.search(r' (L[^;]+;)->toString',raw)[1]
 chat=re.search(re.escape(owner)+r'->([^:]+):Ljava/lang/String;',raw)[1]
 other=re.search(re.escape(owner)+r'->([^:]+):Z',raw.split(', isOtherUserMessage=')[1])[1]
 thrift=probe('sendChatChecked')
 assert 'sendChatChecked_args(seq:' in thrift and 'chatMid:' in thrift and 'lastMessageId:' in thrift and 'LegacyTalkServiceClientImpl' in thrift and 'org/apache/thrift/' in thrift
 with zipfile.ZipFile(f'tc/{apk}.apk') as z:
  r=z.read('resources.arsc')
  for item in ['chat_ui_message_text','chat_ui_text_message_balloon_root','chat_ui_row_contentview_container']:
   assert item.encode() in r or item.encode('utf-16le') in r
 rows.append((apk,code,owner[1:-1].replace('/','.'),chat.strip(),other.strip()))
 print(rows[-1],flush=True)
Path('build/bindings.tsv').write_text(''.join('\t'.join(r)+'\n' for r in rows))
pairs={r[2]:r[3:] for r in rows}
assert all(pairs[r[2]]==r[3:] for r in rows)
source='''package app.zipper.knot;
final class ReceiptRowFields {
    static String[] fields(String model) {
        switch (model) {
'''
for (cls,(chat,other)) in pairs.items():
 source+=f'            case "{cls}": return new String[] {{"{chat}", "{other}"}};\n'
Path('src/runtime/ReceiptRowFields.java').write_text(source+'            default: return null;\n        }\n    }\n}\n')
