import json,sys
W,R,G,K="#FFFFFF","#FF0000","#00FF00","#000000"
E=[]
def add(t,**k):
    E.append({"type":t,**k})
X=lambda x:round(x-960,1)
Y=lambda y:round(y-540,1)
def scr(t,**k): add(t,place="screen",**k)
def text(x,y,s,c,size=13,w=None,align="left",**k):
    k={**k,"max_width":w} if w else k
    scr("text",at=[X(x),Y(y)],size=size,text=s,color=c,align=align,**k)
def lines(l,c,**k): scr("lines",lines=[[X(a),Y(b),X(d),Y(e),w] for a,b,d,e,w in l],color=c,**k)
def box(a,b,c,d,col,**k): scr("box",box=[X(a),Y(b),X(c),Y(d)],color=col,**k)

# reticle
add("lines",lines=[[-465,0,-43,0,2],[43,0,465,0,2],[0,-465,0,-43,2],[0,43,0,465,2]])
P="i*21.55"
add("line",repeat={"i":[2,20,1]},mirror="x",**{"from":[P,"i%10==0 ? -21 : 0"],"to":[P,"i%2==0 ? 20 : 10"]},width="i==10 ? 1 : 1.5")
add("line",repeat={"i":[2,20,1]},mirror="xy",**{"from":[0,P],"to":["i%10==0 ? 20.5 : (i%2==0 ? 11 : 6)",P]},width="i==10 ? 1 : 1.5")
for at,s in ((["s*i*21.55",34],"{s*i/20*top}"),([-50,"s*i*21.55"],"{-s*i/20*top}")):
    add("text",repeat={"i":{"in":[10,20]},"s":{"in":[-1,1]}},at=at,size=16,text=s)
add("path",points=[[-10,20],[0,0],[10,20]],width=1)
add("boxes",boxes=[[48,48,62,62-9],[57,48,62,62]][1:]+[[48,57,62,62]],mirror="xy")
add("text",at=[0,-490],size=16,text="{step==3 ? 'УПЗ-2' : 'УПЗ'}")
ANG="{down ? '-' : ''}{floor(el/100):00}-{el%100:00.0}"
AZ="{floor(az/100):00}-{az%100:00.0}"
add("text",at=[-569,0],size=15,text=ANG,max_width=56)

# target panel
scr("box",box=[X(450.5),Y(4.5),X(692.5),Y(195.5)],fill=False,width=1,color=R)
for y,s,w in((20,"ЦЕПЬ №",58),(36,"Тип Цели:",69),(51,"{locked ? 'Захвачена' : 'Нет Данных'}",83),(67,"Дальность:",76),(82,"Скорость:",67),(97,"Направление:",96),(113,"Азимут:",55),(128,"Возвышение:",90),(144,"Высота:",54)): text(458,y,s,R,w=w)
text(552,67,"{or(target_range,or(range,0)):0000}м",R)
text(544,82,"{speed:0} м/сек",R,w=70,when="speed>0")
text(552,82,"--- м/сек",R,w=54,when="not (speed>0)")
text(557,113,AZ+"д.у.",R,w=67)
text(557,128,ANG+"д.у.",R,w=67)

# turret bearing dial
D=[X(1554),Y(85.3)]
scr("line",repeat={"a":[0,357,3]},**{"from":[0,-48.5],"to":[0,-42.7]},turn={"by":"a"},move=D,width=1.1,color=G)
scr("line",repeat={"a":[0,330,30]},**{"from":[0,-54.7],"to":[0,-42.7]},turn={"by":"a"},move=D,width=2,color=G)
scr("text",repeat={"n":[5,60,5]},at=[f"{D[0]}-67*sin(n*6)",f"{D[1]}+67*cos(n*6)"],size=15,text="{n}",color=G)
scr("box",box=[-12,-31,11.5,16],fill=False,width=1,move=D,color=G)
T=dict(turn={"by":"turret"},move=D)
scr("path",points=[[-10,8.5],[-10,-5],[-2.5,-10],[2.5,-10],[10,-6],[10,8.5]],closed=True,fill=True,color=W,**T)
scr("box",box=[-2.5,-47,2.5,-6],color=W,**T)
scr("path",points=[[-2.5,-10],[-2.5,-47],[2.5,-47],[2.5,-10],[10,-6],[10,8.5],[-10,8.5],[-10,-5]],closed=True,width=1,color=G,**T)
scr("line",**{"from":[-5,-29],"to":[-5,-14]},width=1,color=K,**T)
scr("box",box=[-6.5,-14,-3.5,-3],color="#8C2A2A",**T)
scr("box",box=[-6,2.5,-2,6.5],color="#101080",**T)

# elevation dial
V=[X(1554),Y(240.7)]
scr("circle",at=V,r=45.4,arc=["lo-90","hi-90"],width=5,color=G)
MARKS={"n":["ceil(or(gun_min,-11)/30)*5","floor(or(gun_max,90)/30)*5",5]}
scr("line",repeat=MARKS,**{"from":[0,-55],"to":[0,-46]},turn={"by":"n*6-90"},move=V,width=1.5,color=G)
for end in ("gun_min","gun_max"):
    far=f"has({end}) and abs({end}-round_to({end},30))>({end}>45 ? 22 : 11)"
    scr("line",**{"from":[0,-52],"to":[0,-43]},turn={"by":f"{end}-90"},move=V,width=1.5,color=G,when=f"has({end})")
    scr("text",at=[f"{V[0]}-67*cos({end})",f"{V[1]}-67*sin({end})"],size=12,text="{%s/6:0.0}"%end,color=G,when=far)
scr("text",repeat=MARKS,at=[f"{V[0]}-67*cos(n*6)",f"{V[1]}-67*sin(n*6)"],size=15,text="{n}",color=G)
scr("path",points=[[-33.4,7],[41.4,7],[41.4,24.3],[-25.4,24.3]],closed=True,width=1.5,move=V,color=G)
scr("box",box=[-5,-6,25.5,7],fill=False,width=1.5,move=V,color=G)
U=dict(turn={"by":"max(lo,min(hi,or(gun_pitch,gun)))"},move=V)
scr("line",**{"from":[-46,0],"to":[-5,0]},width=3.5,color=W,**U)
scr("box",box=[-5,-6,8.5,6],color=W,**U)

# left panels
box(285,694,496,1036,"#101010",opacity=0.55)
lines([(285,768,496,768,2),(285,876,496,876,2)],"#B8B8B8")
frame=lambda y0,y1,a,b:[(294.5,y0,a,y0,1),(b,y0,486.5,y0,1),(486.5,y0,486.5,y1,1),(486.5,y1,294.5,y1,1),(294.5,y1,294.5,y0,1)]
lines(frame(710.5,758.5,302.5,458)+frame(786.5,865.5,302.5,376),W)
text(306,712.5,"Режим анализа видео",W,w=146); text(318,740,"ЗЕМЛЯ",W,w=48)
text(306,787,"Углы ПНС",W,w=68)
text(309,815,"Дир, угол:",W,w=68); text(303,838,"Угол Места:",W,w=79)
text(406,815,AZ,W,w=46)
text(406,838,"{elevation<0 ? '-' : ''}{floor(se/100):00}-{se%100:00.0}",W,w=46)
text(304,892,"Боезапас",W,w=60)
ys=[902.5,934,965.5,997.5,1029.5]
lines([(a,y,b,y,1) for y in ys[1:4] for a,b in((294.5,373.5),(407.5,486.5))]+[(294.5,y,486.5,y,1) for y in(ys[0],ys[4])]+[(x,ys[0],x,ys[4],1) for x in(294.5,373.5,407.5,486.5)],W)
for n,y in enumerate((919,951,983,1014)):
    if n!=1: text(334,y,"Нет 0",W,w=37,align="center")
    text(447,y,"0 Нет",W,w=37,align="center")
text(334,951,"{round_local} {ammo:0}",W,w=70,align="center",when="round!=''")
text(334,951,"Нет 0",W,w=37,align="center",when="round==''")

# status bar
box(285,1036,1635,1080,K); box(285,1036,1635,1037.5,W)
cells=[(285,532.5),(535.5,677),(679.5,799),(802,921.5),(924,1239),(1241.5,1452),(1455,1480),(1483,1635)]
scr("boxes",boxes=[[X(a),Y(1039.5),X(b),Y(1077)] for a,b in cells],color=W)
for k in range(8): scr("boxes",boxes=[[X(a),Y(1055+k*2.75),X(b),Y(1077)] for a,b in cells],color="#%02X%02X%02X"%((round(255*0.93**(k+1)),)*3))
def cell(i,*t):
    a,b=cells[i]
    for y,s in zip((1050,1069) if len(t)>1 else (1060,),t): text((a+b)/2,y,s,K,w=round(b-a-8),align="center")
cell(0,"Боевой"); cell(1,"Разведка:","автоматиз. сопров."); cell(2,"Наведение:","{ready ? 'включено' : 'наводится'}")
cell(3,"Вооружение","{weapons>1 ? weapon_name : 'пушка'}")
cell(4,"Орудие: боевой режим {round_local} Отсечка: 5","80 выс./мин без дострела"); cell(5,"Выбран оператор:","наводчик")
cell(7,"{hour:00}:{minute:00}:{second:00}","{year}/{month:00}/{day:00}")


d={"name":{"en":"2S38 day sight","ru":"2С38, дневной прицел"},"crew":"gunner","zoom":[4,9.4,18.8],"smooth_zoom":False,"grows":False,"picture":1.25,"color":R,
"vars":{"lo":"or(gun_min,-11)","hi":"or(gun_max,90)","top":"step==1 ? 25 : (step==2 ? 10 : 5)","az":"round_to(mod(turret+180,360)*100/6,0.1)","gun":"or(gun_elevation,elevation)","el":"round_to(abs(gun)*100/6,0.1)","down":"gun<0","se":"round_to(abs(elevation)*100/6,0.1)"},
"elements":E}
json.dump(d,open(sys.argv[1],'w',encoding='utf8'),ensure_ascii=False,indent=1)
