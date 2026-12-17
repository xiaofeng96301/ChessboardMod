"""Flat grayscale workbench texture. --preview generates layout studies, not game captures."""
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
import sys
root=Path(__file__).resolve().parents[1]
path=root/'src/main/resources/assets/chessboard/gui/workbench.png'
im=Image.new('RGB',(308,224),'white');d=ImageDraw.Draw(im)
def rect(x,y,w,h,c):d.rectangle((x,y,x+w-1,y+h-1),fill=(c,c,c))
rect(0,0,308,32,34)
for i in range(2):
    for j in range(2):rect(13+7*i,10+7*j,6,6,252 if i==j else 108)
rect(183,43,1,135,225);rect(196,56,95,1,224)
rect(0,187,308,37,249);rect(0,187,308,1,225)
rect(269,10,1,12,83)
path.parent.mkdir(parents=True,exist_ok=True); im.save(path)
if '--preview' not in sys.argv:sys.exit()
base=im.copy();font=ImageFont.truetype('C:/Windows/Fonts/msyh.ttc',34)
def label(x,y,t,c=34,center=False):texts.append((x,y,t,c,center))
def slot(x,y):rect(x,y,20,20,221);rect(x+1,y+1,18,18,244)
def btn(x,y,w,h,t,kind=''):
    toggle=kind in ('yes','no');tab=kind in ('tab','current');inv=kind in ('primary','on')
    if tab:rect(x,y+h-(2 if kind=='current' else 1),w,2 if kind=='current' else 1,34 if kind=='current' else 221)
    elif not toggle:rect(x,y,w,h,34 if inv else 245 if kind=='off' else 237)
    label(x+(1 if toggle else w//2),y+(h-9)//2+(0 if tab else 1),t,255 if inv else 131 if kind=='off' else 98 if kind=='tab' else 34,not toggle)
    if toggle:
        tx=x+w-23;ty=y+(h-10)//2;on=kind=='yes'
        rect(tx,ty,21,10,34 if on else 161);rect(tx+(12 if on else 2),ty+2,7,6,255)
for game,dim,actions,slots in [('中国象棋','9 × 10',['默认开局','暗棋开局','全暗棋开局'],['棋盘','象棋']),('五子棋','15 × 15',['默认开局','随机开局'],['棋盘','黑棋','白棋','灰棋']),('飞行棋','15 × 15',['默认开局','和平开局'],['棋盘','红队','黄队','蓝队','绿队'])]:
    im=base.copy();d=ImageDraw.Draw(im);texts=[]
    label(33,12,game,255);label(204,12,dim,255)
    for i in range(-3,4):rect(288+i,16+i,1,1,255);rect(288+i,16-i,1,1,255)
    label(17,43,'开局方式');label(17,104,'棋局码',98);label(196,43,'材质');label(268,43,'重置',34,True)
    for i,action in enumerate(actions):
        x=17+i*161//len(actions);btn(x,58,17+(i+1)*161//len(actions)-3-x,18,action,'current' if not i else 'tab')
    btn(17,80,99,19,'开始新局','primary');btn(120,80,55,19,'悔棋');rect(17,117,158,19,241);rect(17,135,158,1,206);label(22,122,'在此粘贴棋局码',119)
    btn(17,139,77,17,'复制当前局');btn(98,139,77,17,'导入','off');btn(17,161,77 if game!='飞行棋' else 158,17,'侧面菜单','yes')
    if game!='飞行棋':
        btn(98,161,77,17,'胜利效果','no');label(196,147,'棋子模型');btn(196,160,46,18,'经典');btn(246,160,46,18,'新版','on')
    for i,slotName in enumerate(slots):
        y=63+22*i;label(196,y+4,slotName);label(231,y+4,'默认',98);slot(271,y-2)
    label(19,201,'快捷栏',98)
    for i in range(9):slot(74+21*i,195)
    preview=im.resize((1232,896),Image.Resampling.NEAREST);draw=ImageDraw.Draw(preview)
    for x,y,t,c,center in texts:draw.text((x*4,(y+4)*4),t,fill=(c,c,c),font=font,anchor='mm' if center else 'lm')
    dest=root/'design/workbench/flat';dest.mkdir(parents=True,exist_ok=True);preview.save(dest/(game+'.png'))
