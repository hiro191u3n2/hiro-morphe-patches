from pathlib import Path
from xml.etree import ElementTree as E
from PIL import Image, ImageDraw
import subprocess, tempfile, math
r=Path('src/resources/res')
ns='http://schemas.android.com/apk/res/android'
E.register_namespace('android',ns)
def elem(tag, **attrs): return E.Element(tag, {'{'+ns+'}'+k:v for k,v in attrs.items()})
def add(p,t,**a): n=elem(t,**a);p.append(n);return n
def save(name,n):
 p=r/name;p.parent.mkdir(parents=True,exist_ok=True);E.indent(n);E.ElementTree(n).write(p,encoding='utf-8',xml_declaration=True)
rows=['ring','notification','media','alarm','voice','system']
labels=['着信音','通知音','メディア','アラーム','通話音量','システム']
for locale,lbl,mute,title in [('values', ['Ringtone','Notifications','Media','Alarm','Call volume','System'],'Muted','Volume Ace · Amber'),('values-ja',labels,'消音','Volume Ace・アンバー')]:
 root=E.Element('resources')
 for key,s in [*zip(rows,lbl),('mute',mute),('title',title)]:
  E.SubElement(root,'string',name='hiro_va_'+key).text=s
 save(locale+'/hiro_va.xml',root)
root=elem('shape',shape='rectangle');add(root,'solid',color='#DC121311');add(root,'corners',radius='8dp');save('drawable/hiro_va_panel.xml',root)
def make_layout(preview):
 root=elem('LinearLayout',id='@+id/hiro_va_root',orientation='vertical',layout_width='match_parent',layout_height='match_parent',background='@drawable/hiro_va_panel',paddingLeft='4dp',paddingRight='4dp',paddingTop='1dp',paddingBottom='1dp')
 for i,key in enumerate(rows):
  row=add(root,'LinearLayout',id='@+id/hiro_va_row_'+key,orientation='vertical',gravity='center_vertical',layout_width='match_parent',layout_height='0dp',layout_weight='1')
  line=add(row,'LinearLayout',orientation='horizontal',baselineAligned='false',gravity='center_vertical',layout_width='match_parent',layout_height='0dp',layout_weight='2')
  common=dict(layout_height='match_parent',gravity='center_vertical',maxLines='1',scrollHorizontally='false',includeFontPadding='false',fontFamily='sans-serif-medium',textColor='#FFF7F4EE',textSize='12sp',autoSizeTextType='uniform',autoSizeMinTextSize='8dp',autoSizeMaxTextSize='14sp',autoSizeStepGranularity='1px')
  # A weighted column for each string prevents a 100% value from stealing the label's space.
  add(line,'TextView',id='@+id/hiro_va_label_'+key,layout_width='0dp',layout_weight='1.55',text='@string/hiro_va_'+key,**common)
  add(line,'TextView',id='@+id/hiro_va_value_'+key,layout_width='0dp',layout_weight='1',textAlignment='viewEnd',text=(['@string/hiro_va_mute','@string/hiro_va_mute','33%','100%','100%','@string/hiro_va_mute'][i] if preview else '–'),**dict(common,gravity='right|center_vertical',textColor='#FFFFCD6B'))
  track=add(row,'LinearLayout',orientation='horizontal',gravity='center_vertical',layout_width='match_parent',layout_height='0dp',layout_weight='1',baselineAligned='false')
  add(track,'ImageView',layout_width='12dp',layout_height='match_parent',layout_marginRight='3dp',src='@drawable/hiro_va_'+key,scaleType='fitCenter',importantForAccessibility='no')
  add(track,'ImageView',id='@+id/hiro_va_bar_'+key,layout_width='0dp',layout_weight='1',layout_height='4dp',scaleType='fitXY',src='@drawable/hiro_va_meter_'+str([0,0,5,16,16,0][i] if preview else 0),importantForAccessibility='no')
 save('layout/hiro_va_'+('preview' if preview else 'panel')+'.xml',root)
make_layout(False);make_layout(True)
provider=dict(minWidth='170dp',minHeight='220dp',minResizeWidth='88dp',minResizeHeight='138dp',resizeMode='horizontal|vertical',initialLayout='@layout/hiro_va_panel',updatePeriodMillis='0',widgetCategory='home_screen')
save('xml/hiro_va_widget.xml',elem('appwidget-provider',**provider))
save('xml-v31/hiro_va_widget.xml',elem('appwidget-provider',**provider,targetCellWidth='3',targetCellHeight='4',previewLayout='@layout/hiro_va_preview'))
p=r/'drawable-nodpi';p.mkdir(exist_ok=True)
for i in range(17):
 im=Image.new('RGBA',(320,18));d=ImageDraw.Draw(im)
 for j in range(16):d.rounded_rectangle((20*j,1,20*j+17,16),radius=3,fill='#ffb420' if j<i else '#424343')
 im.save(p/('hiro_va_meter_'+str(i)+'.png'))
paths=['<path d="M5 17c2-2 2-4 2-7a5 5 0 0110 0c0 3 0 5 2 7H5zm5 3q2 3 4 0M12 3v2"/>','<path d="M3 5h18v12h-8l-5 4v-4H3zM12 8v4m0 1.8v.2"/>','<path d="M9 17V6l11-3v12M9 9l11-3"/><ellipse cx="6.5" cy="18" rx="2.5" ry="2"/><ellipse cx="17.5" cy="16" rx="2.5" ry="2"/>','<circle cx="12" cy="13" r="7.3"/><path d="M12 9v4h3M3.5 5.5l4-3m9 0l4 3M7 20l-1 1.5M17 20l1 1.5"/>','<path d="M5 3l4-1 2 5-3 2q2 5 7 7l2-3 5 2-1 4q-1 4-5 2C8 18 4 14 2.5 7Q2 4 5 3z"/>','<path d="M10 2h4l.6 3 2 .9 2.7-1.3 2 3.4-2.2 2 .2 2.3 2 1.7-2 3.5-2.8-.8-2 1.2L14 21h-4l-.6-3.1-2-1.1-2.7 1-2-3.5 2.1-2v-2.2L2.7 8.2l2-3.4 2.7 1.1 2-.9z"/><circle cx="12" cy="11.6" r="3"/>']
with tempfile.TemporaryDirectory() as tmp:
 for key,path in zip(rows,paths):
  svg=Path(tmp)/(key+'.svg');svg.write_text('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96"><g fill="none" stroke="#f2eee7" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round">'+path+'</g></svg>')
  subprocess.run(['inkscape',svg,'-o',p/('hiro_va_'+key+'.png')],check=True,stderr=subprocess.DEVNULL)
