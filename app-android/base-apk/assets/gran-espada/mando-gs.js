/* Gran espada. El anfitrión recibe ejes normalizados y cambios de entrada. */
class MandoGS {
  constructor(emitir = () => {}, ajustes = {}) {
    this.emitir = emitir;
    this.cfg = Object.assign({zonaMuerta:.12, carrera:.88, cargaMs:330, nivel2Ms:950, nivel3Ms:1600, recuperacionMs:390, remateMs:780, comboMs:1150}, ajustes);
    this.teclas = new Map(); this.x=0; this.y=0; this.tieneObjetivo=true;
    this.fijado=false; this.carreraFija=false; this.corre=false; this.desenvainada=false;
    this.tajo=null; this.ultimo=''; this.comboHasta=0; this.recHasta=0; this.finRemate=0;
    this.pasoToque=0; this.escenaSoltada=0; this.ultimaSuelta=-Infinity;
    this.ultimoEvento='Listo'; this.entradaReal=null;
  }
  evento(tipo, datos={}) {this.emitir({tipo,...datos});}
  accion(nombre, detalle={}) {this.ultimoEvento=nombre; this.evento('accion',{nombre,...detalle});}
  tecla(id,key,on) {
    let s=this.teclas.get(key); if(!s){s=new Set();this.teclas.set(key,s);}
    const antes=s.size; if(on)s.add(id);else s.delete(id);
    if(Boolean(antes)!==Boolean(s.size))this.evento('boton',{boton:key,pulsado:!!s.size});
  }
  mover(x,y) {
    const n=Math.hypot(x,y), m=Math.min(1,Math.max(0,(n-this.cfg.zonaMuerta)/(1-this.cfg.zonaMuerta)));
    this.x=n?x*m/n:0;this.y=n?y*m/n:0;
    this.actualizarCarrera();
    this.evento('eje',{x:this.eje()[0],y:this.eje()[1]});
  }
  actualizarCarrera() {
    this.corre=this.carreraFija || (!this.desenvainada && this.y>this.cfg.carrera);
    this.tecla('carrera','R',this.corre);
  }
  eje() {return this.carreraFija && !this.x && !this.y ? [0,1]:[this.x,this.y];}
  moverFisico(x,y) {this.mover(x,y);}
  cancelarCarrera(){this.carreraFija=false;this.corre=false;this.tecla('carrera','R',false);this.evento('eje',{x:this.x,y:this.y});}
  objetivo(disponible,fijado=this.fijado) {
    this.tieneObjetivo=!!disponible; const v=this.tieneObjetivo && !!fijado;
    if(v!==this.fijado){this.fijado=v;this.evento('objetivo',{fijado:v});}
  }
  pulsar(id,t) {
    if(id==='mira'){this.objetivo(this.tieneObjetivo,!this.fijado);return;}
    if(id==='carrera'){
      if(this.desenvainada)return;
      this.carreraFija=!this.carreraFija;this.actualizarCarrera();this.evento('eje',{x:this.eje()[0],y:this.eje()[1]});return;
    }
    if(id==='envainar'){
      if(this.tajo)this.soltar('principal',t,true);
      this.reiniciarEfectos();
      this.cancelarCarrera();this.desenvainada=false;this.ultimo='';this.finRemate=0;
      this.tecla(id,'Y',true);this.accion('Envainar');return;
    }
    if(['impulso','evasionSuperior','evasionInferior'].includes(id)){
      this.ultimoEvento=({impulso:'Impulso',evasionSuperior:'Evasión superior',evasionInferior:'Evasión inferior'})[id];
      this.evento('contextual',{id,pulsado:true});return;
    }
    if(['horizontal','guardia','esquiva','impulso','evasionSuperior','evasionInferior'].includes(id))this.pasoToque=0;
    const keys={principal:'X',horizontal:'A',guardia:'R',esquiva:'B'};
    if(!keys[id])return;
    if(id==='principal' && this.tajo)return;
    this.tecla(id,keys[id],true);
    if(id==='principal'){
      const previo=t<=this.comboHasta?this.ultimo:'';
      const remate=this.entradaReal?.principal==='explosion' || (this.entradaReal?.principal==null && t>=this.recHasta && t<this.finRemate);
      const paso=remate?3:t<=this.comboHasta?this.pasoToque%3+1:1;
      this.tajo={t,paso,previo,adelante:this.y>.45,mixto:!!this.teclas.get('A')?.size,remate};
      if(this.tajo.mixto)this.horizontalMixto=true;
      this.desenvainada=true;this.cancelarCarrera();
    }
    if(id==='horizontal'){
      this.horizontalMixto=!!this.tajo;
      if(this.tajo)this.tajo.mixto=true;
    }
    if(id==='guardia')this.accion('Bloquear');
    if(id==='esquiva')this.accion(this.desenvainada || Math.hypot(this.x,this.y)>0?'Rodar':'Agacharse');
  }
  soltar(id,t,cancelado=false) {
    const keys={principal:'X',horizontal:'A',guardia:'R',esquiva:'B',envainar:'Y'};
    if(keys[id])this.tecla(id,keys[id],false);
    if(['impulso','evasionSuperior','evasionInferior'].includes(id))this.evento('contextual',{id,pulsado:false,cancelado});
    if(id==='horizontal' && !cancelado && !this.horizontalMixto){
      this.desenvainada=true;this.cancelarCarrera();
      this.accion(t<=this.comboHasta && this.ultimo==='fuerte'?'Barrido fuerte':'Tajo horizontal');
      this.ultimo='';this.finRemate=0;
    }
    if(id!=='principal' || !this.tajo)return;
    const a=this.tajo;
    const nivel=this.nivelCarga(t);
    this.tajo=null;
    if(cancelado){this.reiniciarEfectos();this.ultimo='';this.finRemate=0;return;}
    const carga=nivel>0;
    const escena=this.escenaAtaque(a,nivel);
    let par=a.mixto?['ascendente','Tajo ascendente']:a.previo==='fuerte'?['barrido','Barrido fuerte']:
      a.previo==='lateral' && a.adelante && carga?['fuerte','Tajo cargado fuerte']:
      (a.remate || (!carga && a.paso===3))?['remate','Explosión']:carga?['cargado','Tajo cargado']:
      a.previo==='vertical'?['lateral','Golpe lateral']:['vertical','Tajo vertical'];
    this.ultimo=par[0];this.comboHasta=t+this.cfg.comboMs;this.recHasta=t+this.cfg.recuperacionMs;
    this.finRemate=carga && !a.remate && !a.mixto?t+this.cfg.recuperacionMs+this.cfg.remateMs:0;
    this.ultimaSuelta=t;this.escenaSoltada=escena;this.pasoToque=carga||a.mixto?0:a.paso;
    this.accion(par[1],{nivel,escena,gesto:carga?'mantener':'toque'});
  }
  nivelCarga(t) {
    if(!this.tajo || this.tajo.mixto || this.tajo.remate)return 0;
    const ms=t-this.tajo.t;
    if(ms>=this.cfg.nivel3Ms)return 3;
    if(ms>=this.cfg.nivel2Ms)return 2;
    return ms>=this.cfg.cargaMs?1:0;
  }
  escenaAtaque(ataque,nivel) {
    if(ataque.remate || nivel===3)return 3;
    if(nivel>0)return Math.max(2,ataque.paso);
    return ataque.paso;
  }
  reiniciarEfectos(){
    this.pasoToque=0;this.escenaSoltada=0;this.ultimaSuelta=-Infinity;this.recHasta=0;
  }
  sincronizar(estado) {
    this.entradaReal=estado?{...estado}:null;
    if(!estado)return;
    if('desenvainada' in estado){this.desenvainada=!!estado.desenvainada;if(this.desenvainada && this.corre)this.cancelarCarrera();}
    if('objetivoDisponible' in estado || 'fijado' in estado)this.objetivo(estado.objetivoDisponible??this.tieneObjetivo,estado.fijado??this.fijado);
  }
  limpiar(t) {
    this.soltar('principal',t,true);
    for(const [key,set] of this.teclas)for(const id of [...set])this.tecla(id,key,false);
    this.reiniciarEfectos();this.carreraFija=false;this.moverFisico(0,0);this.ultimo='';this.finRemate=0;
  }
  vista(t) {
    const ms=this.tajo?Math.max(0,t-this.tajo.t):0;
    const nivel=this.nivelCarga(t);
    const rec=!this.tajo && t<this.recHasta;
    const escena=this.tajo?this.escenaAtaque(this.tajo,nivel):rec?this.escenaSoltada:t<this.finRemate?3:1;
    const icon=['ataque_basico','ataque_basico','carga','explosion'][escena];
    const onda=this.tajo?1:Math.min(1,Math.max(0,(t-this.ultimaSuelta)/300));
    const [x,y]=this.eje();
    return {palancaX:this.x,palancaY:this.y,onda,ms,escena,icon:this.entradaReal?.principal??icon,nivel:this.entradaReal?.nivel??nivel,
      rec:this.entradaReal?.recuperacion??rec,pulsado:!!this.tajo,x,y,mueve:Math.hypot(x,y)>0,
      carrera:this.corre,candado:this.carreraFija,fijado:this.fijado,objetivo:this.tieneObjetivo,
      fuera:this.entradaReal?.desenvainada??this.desenvainada,evento:this.ultimoEvento};
  }
}
if(typeof module!=='undefined')module.exports=MandoGS;