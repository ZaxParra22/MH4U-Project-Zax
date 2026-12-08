# hacer_base.py PULL.json ASSET.json : the factory base (assets/base-zax.json) from a settings pull of Zax's phone.
# (171, Zax: «calca todos mis preset y posición de mis controles y cosas que tengo activas… menos de gráficos y de
# efectos, por algo hicimos preset»; «el menú del juego como de interfaz, que se registre su lugar, función táctil»)
import json, re, sys
pull=json.load(open(sys.argv[1],encoding='utf-8'))
# prefs: every file the pull brings; out of «radial»: the menu's own memory, the effects' levels (graphics) and the
# two functions that are out of the menu (layered armour, rare materials)
# (0.0.6) and the Radial menu's items and preset names: each player's own (0.0.5c, Zax: «que este vacio hasta que el
# jugador le asigne»)
RADIAL_OUT=re.compile(r'^(nivel_.*|lastInQuick|lastSetting|sharpLast|equipoPorCapas|materialesRaros|ruedaObjetos[0-9]*|ruedaNombre[0-9]*|ruedaPagina|arbolDeArmas)$')
prefs={}
for f,keys in pull['prefs'].items():
    kept={k:v for k,v in keys.items() if not (f=='radial' and RADIAL_OUT.match(k))}
    if kept: prefs[f]=kept
# mh4u.ini: everything but graphics and effects
JUEGO_OUT=re.compile(r'^(haze|depth_of_field|radial_blur|motion_blur.*|antialiasing|dither|steady|even_pace|bloom.*|shadow.*|fps_limit|vsync|render.*|sharpness|smooth.*|dynamic.*|facet.*|stereo.*|edge_.*|brightness|contrast|saturation|quality.*)$')
juego=[[k,v] for _,k,v in pull['ini']['mh4u.ini'] if not JUEGO_OUT.match(k)]
# mh4u-app.ini: the monster bars' place (HUD), the bottom screen's rule, and the network's switches; no graphics, no
# colour, no sound level, nothing personal (nickname, address, port, online), no language, no one-time markers
APP_IN={'Graphics':re.compile(r'^MonsterBars'),'Display':re.compile(r'.*'),'Network':re.compile(r'^ChatButton$')}
app=[[s,k,v] for s,k,v in pull['ini']['mh4u-app.ini'] if s in APP_IN and APP_IN[s].match(k)]
# (171, Zax, after a new install on another phone: «sale con ajustes custom… y con los efectos activos; apaga todo efecto
# y todo estilo visual, ya que ellos lo activen») not copied from his phone, fixed: every effect and every visual style
# off (the game's own five come on unless set off), and the app asked to put, at the first start, the level the phone
# suggests (ZaxRadial.applyFirstLevel)
juego+=[[k,'off'] for k in ('bloom','motion_blur','depth_of_field','radial_blur','haze')]
# (0.0.6, Zax: «que sea en 100% la distancia») the field of view of the base: the original framing, whatever his phone has
juego=[[k,v] for k,v in juego if k!='fov']+[['fov','1.000000']]
app+=[['Graphics','GlowRadius','0'],['Graphics','BlurRadius','0'],['Graphics','SceneFacets','off'],['Graphics','FacetStrength','0'],['Graphics','StereoDepth','0']]
prefs['zax-calidad']={'first_level':{'t':'boolean','v':True}}
# (171, Zax: «preset general: la red y el chat de voz apagados, que los nuevos lo habiliten») fixed too, whatever his
# phone has: the network off and the voice chat off (its microphone silent), for each new player to turn on
# (172, Zax: «conectarte a una sala, directamente a jugar: este que esté apagado, y el online también apagado»)
app+=[['Network','Online','off'],['Network','AutoJoin','off']]
prefs['zax-voz']={'on':{'t':'boolean','v':False},'muted':{'t':'boolean','v':True}}
out={'version':1,'hecha':pull['hecha'],'prefs':prefs,'juego':juego,'app':app}
json.dump(out,open(sys.argv[2],'w',encoding='utf-8'),ensure_ascii=False,separators=(',',':'))
print('prefs',{f:len(v) for f,v in prefs.items()},'| juego',len(juego),'| app',len(app))
left=[k for _,k,_ in pull['ini']['mh4u.ini'] if JUEGO_OUT.match(k)]+[f'[{s}] {k}' for s,k,_ in pull['ini']['mh4u-app.ini'] if not (s in APP_IN and APP_IN[s].match(k))]
print('fuera:',', '.join(left))
