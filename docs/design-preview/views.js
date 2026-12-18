"use strict";
const themes = [
  ["清屿","趋势总览","先看走势，再看账户。","mint"],
  ["月相","资产配置","对照三类资产的占比。","night"],
  ["彩铅","手绘分流","沿着色带找到每一笔持仓。","pencil"],
  ["朱印","涨跌月历","从交易日查到收盘价。","seal"],
  ["蓝调","持仓速览","把涨跌和持仓放在一起。","blue"]
];
const pages = ["日历","总览","统计","持仓"];
const icons = {
  eye:'M2 12Q12-2 22 12Q12 26 2 12Z M15.5 12a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0',
  blind:'M3 3L21 21M9 5Q16 3 22 12L19 15M15 18Q8 21 2 12L5 8',
  stats:'M4 20V10M12 20V4M20 20V14',
  calendar:'M5 5h14q2 0 2 2v12q0 2-2 2H5q-2 0-2-2V7q0-2 2-2ZM8 3v4M16 3v4M3 10h18M8 14h1m3 0h1m3 0h1m-9 3h1m3 0h1',
  home:'M3 10 12 3l9 7v9q0 2-2 2h-5v-7h-4v7H5q-2 0-2-2Z',
  wallet:'M18 8V4L5 6Q3 6 3 9v9q0 2 2 2h14q2 0 2-2V10q0-2-2-2H4M21 12h-5v4h5',
  bank:'M2 8 12 3l10 5ZM6 11v6m6-6v6m6-6v6M3 20h18',
  stock:'M3 20V4M3 20h18M6 14l5-6 4 3 6-7M16 4h5v5',
  coin:'M22 12a10 10 0 1 1-20 0a10 10 0 1 1 20 0M9 7v10M7 7h6a2.5 2.5 0 0 1 0 5H9m4 0a2.5 2.5 0 0 1 0 5H7m4-12v2m3-2v2m-3 10v2m3-2v2',
  settings:'M3 7h5m5 0h8M3 17h9m5 0h4M8 7a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0M12 17a2.5 2.5 0 1 0 5 0a2.5 2.5 0 1 0-5 0',
  back:'M15 5 8 12l7 7', next:'M9 5l7 7-7 7', close:'M5 5l14 14M5 19 19 5',
  ok:'M4 12l5 5L20 6', arrow:'M4 12h16m-6-6 6 6-6 6', layers:'M2 7l10-5 10 5-10 5zM2 12l10 5 10-5M2 17l10 5 10-5',
  rising:'M5 17 18 4M7 4h11v11', falling:'M5 5l13 13M7 18h11V7'
};
const icon=(key,w=22)=>`<svg class="icon" width="${w}" height="${w}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="${icons[key]}"/></svg>`;
const button=(action,label,html,style="",attributes="")=>`<button class="${style}" type="button" aria-label="${label}" data-action="${action}" ${attributes}>${html}</button>`;
const eye=(s)=>button("eye",s.hidden?"显示金额":"隐藏金额",icon(s.hidden?"blind":"eye",21),"icon-btn");
const settings=()=>button("settings","显示设置",icon("settings",21),"icon-btn");
const num=(value,digits=2)=>Math.abs(value).toLocaleString("en-US",{minimumFractionDigits:digits,maximumFractionDigits:digits});
const sign=value=>value>.0001?"+":value<-.0001?"−":"";
const color=value=>value>.0001?"gain":value<-.0001?"loss":"neutral";
const dateLabel=(i,full=false)=>{
  const d=new Date(Date.UTC(2026,11,i));
  const m=d.getUTCMonth()+1, n=d.getUTCDate();
  return full?`${m}月${n}日`:`${m}.${String(n).padStart(2,"0")}`;
};
const control=(items,selected,prefix,style="segments")=>`<div class="${style}">${items.map(([key,text])=>button(`${prefix}:${key}`,text,text,"",`aria-pressed="${selected===key}"`)).join("")}</div>`;
// All prices are illustrative. The same position data drives the five views.
const funds=[
  {name:"沪深300 ETF",code:"SH510300",qty:100000,p:4.069,prev:4.071},
  {name:"创业板 ETF",code:"SZ159915",qty:30000,p:6.24,prev:6.10},
  {name:"比特币",code:"BTC",qty:.25,p:600032,prev:601952}
];
const bank=482200, settlement=60100.36;
const shares=(i)=>funds.map((f,k)=>{
  const weekday=new Date(Date.UTC(2026,11,i)).getUTCDay();
  const d=k===2?i:weekday===6?i-1:weekday===0?i-2:i;
  const j=17-d;
  const prices=[[4.069,4.071,4.065,4.07,4.067,4.067,4.067,4.093],[6.24,6.1,6.075,6.132,6.035,6.035,6.035,5.989],[600032,601952,598800,592000,591080,587400,590176,585900]];
  const p=prices[k][j]??+(f.p*(1-j*(k===1?.0025:.00145)+.019*Math.sin(.77*j+k)+.023*Math.cos(.44*j+k)+.011*Math.sin(2.1*j)-.037*Math.exp(-Math.pow(j-23,2)/30))).toFixed(k===2?0:3);
  return {...f,p,day:d,value:Math.round(p*f.qty*100)/100};
});
const series=Array.from({length:93},(_,n)=>{
  const day=n-75, pos=shares(day), value=Math.round((bank+settlement+pos.reduce((v,p)=>v+p.value,0))*100)/100;
  return {day,pos,value};
});
const at=i=>series[75+i];
const daily=i=>Math.round((at(i).value-at(i-1).value)*100)/100;
const total=at(17).value;
const groups=[
  {key:"bank",name:"银行存款",detail:"招商银行",value:bank},
  {key:"stock",name:"证券账户",detail:"中信证券",value:at(17).pos[0].value+at(17).pos[1].value+settlement},
  {key:"coin",name:"数字资产",detail:"BTC",value:at(17).pos[2].value}
];
const state=themes.map(()=>({tab:1,range:30,day:11,month:12,pct:false,red:false,hidden:false,overlay:null,asset:-1,point:null}));
const screens=document.getElementById("screens"), choices=document.getElementById("choices");
const initial=themes.findIndex(t=>t[3]===location.hash.slice(1));
let selected=Math.max(0,initial), compare=initial<0&&(location.hash==="#compare"||innerWidth>=1000);
function money(s,v,digits=2){return s.hidden?"••••••":num(v,digits)}
function signed(s,v,pct=false,digits=2){return s.hidden?"••••":`${sign(v)}${num(v,digits)}${pct?"%":""}`}
function mainValue(s,v=total){
  const [yuan,cents]=money(s,v).split(".");
  return `<span class="money"><small>¥</small>${yuan}${cents?`<em>.${cents}</em>`:""}</span>`;
}
function change(s,day=17,label="今日",previous=at(day-1).value){
  const v=daily(day);
  return `<div class="change"><span>${label}</span><b class="${s.hidden?"":color(v)}">${signed(s,v)} <i>${signed(s,v/previous*100,true)}</i></b></div>`;
}
function axisPoint(points,index,width,height,lo,hi){
  const x=(index/(points.length-1))*width,y=height-(points[index].value-lo)/(hi-lo)*height;
  return [x,y];
}
function graph(s,t,h=162){
  if(s.hidden)return `<div class="veil" style="height:${h+28}px">${icon("blind",28)}资产走势已隐藏</div>`;
  const data=series.slice(-s.range),vals=data.map(d=>d.value);
  const lo=Math.min(...vals),hi=Math.max(...vals),w=338;
  const points=data.map((d,i)=>axisPoint(data,i,w,h-32,lo,hi)).map(([x,y])=>[x,y+18]);
  const line=points.map(([x,y],index)=>`${index?"L":"M"}${x.toFixed(2)} ${y.toFixed(2)}`).join(" ");
  const last=points.length-1;
  const focus=s.point==null?last:Math.min(last,s.point),[x,y]=points[focus];
  const dataPos=points.map(([x],idx)=>`<rect x="${x-w/last/2}" y="0" width="${w/last+0.15}" height="${h}" fill="transparent" data-pos="${idx}"/>`).join("");
  const graphId=`tint-${t}`;
  const fill=t===2?`<pattern id="${graphId}" width="6" height="5" patternUnits="userSpaceOnUse"><path d="M0 5L6 0" stroke="currentColor" opacity=".3" stroke-width="1.2"/></pattern>`:
    `<linearGradient id="${graphId}" x1="0" x2="0" y1="0" y2="1"><stop offset="0%" stop-color="currentColor" stop-opacity="${t===0?.32:.23}"/><stop offset="100%" stop-color="currentColor" stop-opacity="0.015"/></linearGradient>`;
  const path=`<path d="${line} V${h} H0 Z" fill="url(#${graphId})"/><path d="${line}" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linejoin="round" stroke-linecap="round"/>`;
  const lineGrid=[.17,.52,.87].map(n=>`<path d="M0 ${n*h}h338" stroke="var(--line)" stroke-dasharray="3 4"/>`).join("");
  return `<div class="chart"><svg aria-label="${s.range} 天资产曲线，点按查阅每天的余额" role="slider" aria-valuemin="0" aria-valuemax="${last}" aria-valuenow="${focus}" aria-valuetext="${dateLabel(data[focus].day,true)} ${num(data[focus].value)}" tabindex="0" data-chart="true" viewBox="0 0 ${w} ${h}"><defs>${fill}</defs>${lineGrid}${path}
    <path class="cursor" d="M${x} 3V${h}" stroke="currentColor" opacity=".52" stroke-dasharray="2 4"/>
    <circle cx="${x}" cy="${y}" r="8" fill="currentColor" opacity=".15"/><circle cx="${x}" cy="${y}" r="4.5" stroke="var(--paper)" stroke-width="2" fill="currentColor"/>${dataPos}</svg>
    <div class="axis">${[0,1,2,3].map(p=>`<span>${dateLabel(data[Math.round(last*p/3)].day)}</span>`).join("")}</div></div>`;
}
function above(s,t,title="Gather"){
  return `<div class="top-line"><h2>${title}</h2>${eye(s)}${settings()}</div>`;
}
function spanInfo(s){
  const ref=series.at(-s.range),point=s.point==null?at(17):series.at(-s.range+s.point);
  return s.point==null?`<span>近 ${s.range} 天</span> <b class="${s.hidden?"":color(total-ref.value)}">${signed(s,total-ref.value)}</b>`:
      `<span>${dateLabel(point.day,true)}</span> <b>${money(s,point.value)}</b>`;
}
function ranges(s){return control([[7,"7 天"],[30,"30 天"],[90,"90 天"]],s.range,"range","ranges")}
function sectionTitle(text,action,title){
  return `<div class="section-title"><h3>${text}</h3>${action?button(action,title,`${title}${icon("next",15)}`,"text-link"):""}</div>`;
}
function accounts(s,sub=true){
  return `<div class="accounts">${groups.map((g,i)=>button(`account:${i}`,g.name,`
      <span class="token token-${i}">${icon(g.key,20)}</span>
      <span class="description">${g.name}${sub?`<small>${g.detail}</small>`:""}</span>
      <strong>${money(s,g.value)}</strong>${icon("next",16)}`,"account")).join("")}</div>`;
}
function mint(s,t){
  return `${above(s,t)}<div class="mint-balance"><span>总资产 · CNY</span>${mainValue(s)}${change(s)}</div>
    <section class="mint-chart"><div class="flex"><div class="span-info">${spanInfo(s)}</div>${ranges(s)}</div>
    ${graph(s,t,136)}</section>
    ${sectionTitle("我的账户","tab:2","查看分布")}
    <div class="strip">${groups.map((g,i)=>`<span style="width:${100*g.value/total}%;background:var(--c${i})"></span>`).join("")}</div>
    ${accounts(s)}`;
}
function annulus(s,t){
  if(s.hidden)return `<div class="veil" style="height:265px">${icon("blind",32)}资产分布已隐藏</div>`;
  const focus=s.asset<0?null:groups[s.asset], selected=focus?focus.value:total;
  let acc=0;
  const arcs=[1,0,2].map(i=>{
    const part=groups[i].value/total*360, from=acc+1,end=acc+part-1;
    acc+=part;
    const point=a=>[Math.sin(a*Math.PI/180)*111,-Math.cos(a*Math.PI/180)*111];
    return `<path d="M${point(from)}A111 111 0 ${part>180?1:0} 1 ${point(end)}" stroke="var(--c${i})" fill="none" stroke-width="${s.asset===i?27:21}" opacity="${!focus||s.asset===i?1:.25}" data-action="asset:${i}"/>`;
  }).join("");
  const ticks=Array.from({length:80},(_,i)=>`<path d="M0 -132v${i%5?3:7}" stroke="currentColor" opacity="${i%5?.35:.72}" transform="rotate(${i*4.5})"/>`).join("");
  return `<div class="wheel"><svg viewBox="-138 -138 276 276" aria-label="资产分布图" role="img">${ticks}${arcs}</svg>
    <div class="wheel-text"><span>${focus?focus.name:"总资产 · CNY"}</span><strong>${money(s,selected)}</strong>${focus?`<b>${num(selected/total*100,1)}%</b>`:`<b class="gain">${signed(s,daily(17))} 今日</b>`}</div></div>`;
}
function night(s,t){
  return `${above(s,t,"资产构成")}<div class="moon-date"><span>12 月 17 日</span><span>星期四</span></div>
    ${annulus(s,t)}<section class="moon-types">${[1,0,2].map(i=>button(`asset:${i}`,groups[i].name,`<i style="background:var(--c${i})"></i><span class="description">${groups[i].name}<small>${groups[i].detail}</small></span><b>${money(s,groups[i].value)}</b><strong>${s.hidden?"•••":num(groups[i].value/total*100,1)+"%"}</strong>`,"moon-type",`aria-pressed="${s.asset===i}"`)).join("")}</section>
    ${button("tab:2","查看资产走势",`<span>近 30 天变化</span><b class="${s.hidden?"":"gain"}">${signed(s,total-series.at(-30).value)}</b>${icon("arrow",19)}`,"night-link")}`;
}
function pencilFlow(s){
  if(s.hidden)return `<div class="veil" style="height:280px">${icon("blind",26)}资产分流已隐藏</div>`;
  const paths=[], labels=[];
  function ribbon(a,b,top,bottom,width,tint){
    const mid=(a+b)/2;
    const line=(y,z)=>`C${mid} ${y},${mid} ${z},${b} ${z}`;
    paths.push(`<path d="M${a} ${top}${line(top,bottom)}v${width}C${mid} ${bottom+width},${mid} ${top+width},${a} ${top+width}Z" fill="${tint}" fill-opacity=".34" stroke="${tint}" stroke-width="1.05"/>`);
    for(let n=1;n<width;n+=2)paths.push(`<path d="M${a} ${top+n}${line(top+n,bottom+n)}" stroke="${tint}" stroke-opacity=".3" stroke-width=".8" fill="none"/>`);
    paths.push(`<path d="M${b-6} ${bottom+width/2-3}l6 3-6 3" stroke="var(--ink)" stroke-width="1.4" fill="none"/>`);
  }
  function label(x,y,w,h,main,cash,tone,action){
    const key=`var(--c${tone})`;
    labels.push(`<g data-action="${action}" class="flow-node" role="button" tabindex="0" aria-label="${main}，${num(cash)} 元">
      <path d="M${x+6} ${y+1}q${w/2-5} -2 ${w-12} 0q6 1 5 6l1 ${h-13}q-1 6-6 6l-${w-13} -1q-7 0-6-6V${y+7}q0-6 6-6Z" fill="var(--paper)" stroke="var(--ink)" stroke-width="1.6"/>
      <text x="${x+w/2}" y="${y+h/2-2}" text-anchor="middle">${main}</text>
      <text x="${x+w/2}" y="${y+h/2+15}" text-anchor="middle" class="flow-amt">${num(cash/10000,2)} 万</text>
      <path d="M${x+w*.2} ${y+h/2+18}q${w*.3} -2 ${w*.6} -1" stroke="${key}" stroke-width="2" fill="none"/></g>`);
  }
  const nodes=[[1,10,99],[0,140,72],[2,246,50]], k=131/total;
  let left=87;
  nodes.forEach(([i,y,h])=>{
    const a=groups[i], wid=k*a.value,center=y+h/2;
    ribbon(59,122,left,center-wid/2,wid,`var(--c${i})`);
    label(122,y,79,h,["招商银行","中信证券","数字资产"][i],a.value,i,`account:${i}`);
    left+=wid;
    let begin=center-wid/2;
    const leaves=i===1?[["沪深300",at(17).pos[0].value,0,0],["创业板",at(17).pos[1].value,53,1],["可用现金",settlement,105,-1]]:
      i===0?[["存款余额",bank,165,-1]]:[["BTC",at(17).pos[2].value,243,2]];
    leaves.forEach(([key,v,to,pos],j)=>{
      const tint=`var(--c${i===1&&j>0?j+2:i})`;
      ribbon(201,264,begin,to+23-v*k/2,v*k,tint);
      label(264,to,78,47,key,v,i===1&&j>0?j+2:i,pos<0?`account:${i}`:`position:${pos}`);
      begin+=v*k;
    });
  });
  return `<svg class="flow" viewBox="-1 -4 347 309" role="group" aria-label="总资产按证券、存款、数字资产分到五笔持仓或余额">${paths.join("")}
     <path d="M2 85q30-3 56 0l1 136q-24 2-56-1z" stroke="currentColor" fill="var(--paper)" stroke-width="1.9"/>
     <text x="30" y="151" text-anchor="middle">总资产</text><text x="30" y="170" text-anchor="middle" class="flow-amt">${num(total/10000,1)}万</text>
     <path d="M11 174l36 -2m-30 6 23-2" stroke="var(--ink)" stroke-width="1.6"/>${labels.join("")}</svg>`;
}
function pencil(s,t){
  return `${above(s,t,"我的资产手帐")}<div class="pencil-hero">${mainValue(s)}${change(s)}</div>
    ${sectionTitle("钱在哪里","tab:2","看走势")}
    ${pencilFlow(s)}<div class="pencil-note">${button("recovered","12 月 11 日收盘明细",`${icon("calendar",23)}<span>12 月 11 日 · 已补记</span>${icon("next",18)}`)}</div>`;
}
function dayGrid(s,t){
  const dec=s.month===12,offset=dec?1:6,days=dec?31:30,last=dec?17:30;
  const nFor=d=>dec?d:d-30;
  const list=Array.from({length:days},(_,i)=>i+1);
  const active=list.filter(d=>d<=last);
  const rising=active.filter(d=>daily(nFor(d))>0).length,falling=active.filter(d=>daily(nFor(d))<0).length;
  const now=nFor(last),start=nFor(0),delta=at(now).value-at(start).value;
  const monthChange=s.pct?delta/at(start).value*100:delta;
  const body=list.map(d=>{
    if(d>last)return `<span class="later">${d}</span>`;
    const n=nFor(d),val=daily(n);
    const text=s.hidden?"••":s.pct?signed(s,val/at(n-1).value*100,true):Math.abs(val)>=10000?`${signed(s,val/1e4,false,1)}万`:signed(s,val,false,0);
    return button(`day:${n}`,`${dateLabel(n,true)}，${text}`,`<span>${d}</span><small>${text}</small>`,`grid-day ${s.hidden?"":color(val)}`,`aria-pressed="${n===s.day}"`);
  }).join("");
  return `<div class="calendar-controls"><div class="month-chooser">${button("month:11","上个月",icon("back",16),"icon-btn",dec?"":"disabled")}<b>${s.month} 月</b>${button("month:12","下个月",icon("next",16),"icon-btn",dec?"disabled":"")}</div>
     ${control([["money","金额"],["pct","涨跌幅"]],s.pct?"pct":"money","calendarMode")}</div>
    <div class="calendar-grid">${[..."一二三四五六日"].map(k=>`<span class="wd">${k}</span>`).join("")}${"<i></i>".repeat(offset)}${body}</div>
    <div class="calendar-results"><span>本月变化 <b class="${s.hidden?"":color(delta)}">${signed(s,monthChange,s.pct)}</b></span><span>${s.hidden?"•••":`${rising} 涨　${falling} 跌`}</span></div>`;
}
function dayEntry(s){
  const day=s.day,rec=day>=11&&day<=16,d=daily(day);
  return button(`detail:${day}`,`${dateLabel(day,true)}持仓明细`,`
      <span class="description">${dateLabel(day,true)}${rec?`<i>已补记</i>`:""}<small>${day===17?"当日估值":"收盘估值"}</small></span>
      <span><strong>${money(s,at(day).value)}</strong><small class="${s.hidden?"":color(d)}">${signed(s,d)}</small></span>${icon("next",17)}`,"day-entry");
}
function seal(s,t){
  return `<div class="seal-top"><h2>资产月历</h2><span class="seal-date">二〇二六</span>${eye(s)}${settings()}</div>
    <div class="seal-value"><span>总资产</span>${mainValue(s)}</div>
    ${dayGrid(s,t)}${dayEntry(s)}${button("tab:2","查看资产曲线",`查看资产曲线 ${icon("arrow",18)}`,"seal-link")}`;
}
function posList(s){
  return `<div class="position-list">${at(17).pos.map((f,i)=>{
    const diff=(f.p-f.prev)/f.prev*100;
    return button(`position:${i}`,f.name,`
       <span class="description">${f.name}<small>${f.code}</small></span>
       <span class="position-value">${money(s,f.value)}<small>${s.hidden?"••••":num(f.p,i===0?3:2)}</small></span>
       <span class="tags ${s.hidden?"":color(diff)}">${signed(s,diff,true)}</span>`,"position");
  }).join("")}</div>`;
}
function blue(s,t){
  return `<div class="blue-header">${above(s,t)}<div class="blue-money"><span>总资产 · CNY</span>${mainValue(s)}</div>
    ${change(s)}</div>
    ${sectionTitle("我的持仓","tab:3","全部持仓")}
    <div class="hold-head"><span>12.17　15:00</span><span>市值 / 单价</span><span>涨跌幅</span></div>${posList(s)}
    <div class="flex blue-trend">${ranges(s)}<div class="span-info">${spanInfo(s)}</div></div>${graph(s,t,104)}`;
}
function calendar(s,t){
  return `${above(s,t,"资产日历")}<div class="month-hero">${mainValue(s)}${change(s)}</div>${dayGrid(s,t)}${dayEntry(s)}`;
}
function stats(s,t){
  return `${above(s,t,"资产统计")}<div class="flex stats-select"><div class="span-info">${spanInfo(s)}</div>${ranges(s)}</div>${graph(s,t,133)}${sectionTitle("资产分布")}<div class="stats-wheel">${annulus(s,t)}
      <div class="wheel-key">${groups.map((g,i)=>button(`asset:${i}`,g.name,`<span><i style="background:var(--c${i})"></i>${g.name}</span><b>${s.hidden?"••":num(g.value/total*100,1)+"%"}</b>`,"wheel-legend")).join("")}</div></div>
      ${button("recovered","查看历史收盘明细",`查看历史收盘明细 ${icon("arrow",18)}`,"seal-link")}`;
}
function portfolio(s,t){
  const pos=at(17).pos.reduce((v,p)=>v+p.value,0);
  return `${above(s,t,"资产持仓")}<div class="month-hero"><span>持仓市值 · CNY</span>${mainValue(s,pos)}${change(s,17,"行情变动",at(16).value-bank-settlement)}</div>
      ${sectionTitle("证券与数字资产")}<div class="hold-head"><span>12.17　15:00</span><span>市值 / 单价</span><span>涨跌幅</span></div>${posList(s)}
      <div class="cash-line"><span>证券可用现金</span><b>${money(s,settlement)}</b></div>
      ${button("recovered","查看历史收盘明细",`查看历史收盘明细 ${icon("arrow",18)}`,"seal-link")}`;
}
function modal(s){
  const [what,id]=s.overlay.split(":"),i=Number(id);
  let head="",body="";
  const row=(title,value)=>`<div class="fact"><span>${title}</span><b>${value}</b></div>`;
  if(what==="detail"){
    const d=at(i);
    head=dateLabel(i,true)+" · 资产记录";
    body=`${row("总资产",money(s,d.value))}${row("资金余额",money(s,bank+settlement))}${row("持仓市值",money(s,d.value-bank-settlement))}
      <h4>当日持仓 · CNY</h4>${d.pos.map((p,n)=>`<div class="price-row"><span>${p.name}<small>${dateLabel(p.day,true)}${n===2?" 晚间报价":" 收盘价"}</small></span><span><b>${money(s,p.value)}</b><small>${s.hidden?"••••":num(p.qty,n===2?2:0)+" × "+num(p.p,n===2?2:3)}</small></span></div>`).join("")}
      <div class="caption">${i>=11&&i<=16?"已按历史持仓补记 · 12 月 17 日":"按当日持仓估值"}</div>`;
  }else if(what==="account"){
    const a=groups[i];head=a.name;
    body=row(a.detail,money(s,a.value))+row("占总资产",s.hidden?"••":num(100*a.value/total,2)+"%")+
      (i===1?row("证券可用现金",money(s,settlement))+at(17).pos.slice(0,2).map(f=>row(f.name,money(s,f.value))).join(""):"");
  }else if(what==="position"){
    const f=at(17).pos[i];head=f.name;
    body=row("代码",f.code)+row("数量",money(s,f.qty,i===2?2:0))+row("报价",money(s,f.p,i===0?3:2))+row("持仓市值",money(s,f.value))+row(i===2?"24 小时涨跌":"较昨收变化",signed(s,100*(f.p-f.prev)/f.prev,true));
  }else{
    head="显示设置";
    body=`<h4>涨跌配色</h4>${control([["green","绿涨红跌"],["red","红涨绿跌"]],s.red?"red":"green","direction")}
      <h4>金额隐私</h4>${control([["show","显示金额"],["hide","隐藏金额"]],s.hidden?"hide":"show","privacy")}
      <h4>每日记录</h4><p>打开后自动核对历史收盘价，保留每天的持仓数量和估值依据。</p>`;
  }
  return `<div class="shade" data-action="close"><section class="sheet" role="dialog" aria-label="${head}"><div class="sheet-head"><h3>${head}</h3>${button("close","关闭",icon("close"),"icon-btn")}</div>${body}</section></div>`;
}
function renderPhone(t){
  const s=state[t], name=themes[t][3];
  const slot=document.querySelector(`[data-phone="${t}"]`);
  const previousTop=slot.querySelector(".paper")?.scrollTop||0;
  const show=s.tab===1?[mint,night,pencil,seal,blue][t]:[calendar,null,stats,portfolio][s.tab];
  const time=`<div class="system" aria-hidden="true"><b>9:41</b><span>示例</span><svg width="58" height="15" viewBox="0 0 58 15" fill="currentColor"><path d="M1 12v-2h2v2zm4 0V8h2v4zm4 0V6h2v6zm4 0V3h2v9zM19 5q8-7 16 0l-8 8z"/><rect x="38" y="3" width="17" height="9" rx="2" fill="none" stroke="currentColor" stroke-width="1.2"/><path d="M56 6h1v3h-1zM40 5h12v5H40z"/></svg></div>`;
  const nav=`<nav aria-label="页面">${pages.map((p,index)=>button(`tab:${index}`,p,`${icon(["calendar","home","stats","wallet"][index],20)}<span>${p}</span>`,"tab",`aria-pressed="${s.tab===index}"`)).join("")}</nav>`;
  slot.className=`handset ${name}${s.red?" red-up":""}${s.tab===1?" primary":""}${s.hidden?" private":""}`;
  slot.innerHTML=`<div class="surface" ${s.overlay?"inert":""}>${time}<div class="paper">${show(s,t)}</div>${nav}<div class="gesture"></div></div>${s.overlay?modal(s):""}`;
  slot.querySelector(".paper").scrollTop=previousTop;
  if(s.overlay)slot.querySelector(".sheet").onclick=e=>{if(!e.target.closest("button"))e.stopPropagation()};
}
function render(){
  document.body.classList.toggle("compare",compare);
  document.querySelector("#compare").setAttribute("aria-pressed",String(compare));
  document.querySelector("#focus").setAttribute("aria-pressed",String(!compare));
  choices.innerHTML=themes.map(([name,topic,,style],i)=>button(`choose:${i}`,`${name} · ${topic}`,`<span class="swatch ${style}"><i></i></span><span>${name}<small>${topic}</small></span>`,"choice",`aria-pressed="${i===selected}"`)).join("");
  const order=compare?[0,1,2,3,4]:[selected];
  screens.innerHTML=order.map(i=>`<article class="sample"><div class="view-title">${button(`choose:${i}`,themes[i][0],`<strong>${themes[i][0]}</strong><span>${themes[i][1]}</span>${icon("next",16)}`)}</div><div class="handset" data-phone="${i}"></div></article>`).join("");
  order.forEach(renderPhone);
  fit();
}
function fit(){
  document.querySelectorAll(".sample").forEach(item=>{
    const scale=item.clientWidth/390;
    item.style.setProperty("--scale",scale);
    item.style.setProperty("--height",`${844*scale}px`);
  });
}
function setCompare(value){
  compare=value;
  location.hash=compare?"compare":themes[selected][3];
  render();
  window.scrollTo(0,0);
}
window.addEventListener("hashchange",()=>{
  const index=themes.findIndex(t=>t[3]===location.hash.slice(1));
  const board=index<0&&(location.hash==="#compare"||innerWidth>=1000);
  if(board===compare&&(board||Math.max(0,index)===selected))return;
  selected=Math.max(0,index);
  compare=board;
  render();
});
function act(t,action){
  const s=state[t], [op,key]=action.split(":"),i=Number(key);
  if(op==="choose"){selected=i;setCompare(false);return}
  if(op==="tab"){s.tab=i;s.point=null}
  if(op==="eye")s.hidden=!s.hidden;
  if(op==="privacy")s.hidden=key==="hide";
  if(op==="direction")s.red=key==="red";
  if(op==="asset")s.asset=s.asset===i?-1:i;
  if(op==="range"){s.range=i;s.point=null}
  if(op==="day")s.day=i;
  if(op==="month"){s.month=i;s.day=i===12?11:0}
  if(op==="calendarMode")s.pct=key==="pct";
  if(["account","detail","position","settings"].includes(op))s.overlay=action;
  if(op==="recovered")s.overlay="detail:11";
  if(op==="close")s.overlay=null;
  renderPhone(t);
  const phone=document.querySelector(`[data-phone="${t}"]`);
  if(op==="tab")phone.querySelector(".paper").scrollTop=0;
  if(op==="day")phone.querySelector(".day-entry")?.scrollIntoView({block:"nearest",behavior:"instant"});
}
document.addEventListener("click",e=>{
  const target=e.target.closest("[data-action]");
  if(!target)return;
  const t=Number(target.closest("[data-phone]")?.dataset.phone||0);
  const fromKey=e.detail===0;
  act(t,target.dataset.action);
  if(fromKey&&target.dataset.action.startsWith("choose:")){
    choices.querySelector('[aria-pressed="true"]')?.focus({preventScroll:true});
  }else if(fromKey){
    const slot=document.querySelector(`[data-phone="${t}"]`);
    const focus=slot?.querySelector(`.sheet .icon-btn, [data-action="${target.dataset.action}"]`)||slot?.querySelector(".tab[aria-pressed=true]");
    focus?.focus({preventScroll:true});
  }
});
function selectPoint(el,i,focus=false){
  const slot=el.closest("[data-phone]"), t=Number(slot.dataset.phone);
  state[t].point=Math.min(state[t].range-1,Math.max(0,i));
  renderPhone(t);
  if(focus)slot.querySelector("[data-chart]").focus({preventScroll:true});
}
document.addEventListener("pointerdown",e=>{
  const point=e.target.closest("[data-pos]");
  if(point)selectPoint(point,Number(point.dataset.pos));
});
document.addEventListener("keydown",e=>{
  const node=e.target.closest(".flow-node");
  if(node&&["Enter"," "].includes(e.key)){
    e.preventDefault();node.dispatchEvent(new MouseEvent("click",{bubbles:true}));return;
  }
  const chart=e.target.closest("[data-chart]");
  if(chart&&["ArrowLeft","ArrowRight"].includes(e.key)){
    e.preventDefault();selectPoint(chart,Number(chart.getAttribute("aria-valuenow"))+(e.key==="ArrowLeft"?-1:1),true);
  }
  if(e.key==="Escape"){
    const modal=e.target.closest(".handset:has(.sheet)")||document.querySelector(".handset:has(.sheet)");
    if(modal)act(Number(modal.dataset.phone),"close");
    else if(!compare)setCompare(true);
  }
});
document.getElementById("compare").onclick=()=>setCompare(true);
document.getElementById("focus").onclick=()=>setCompare(false);
window.addEventListener("resize",fit);
render();
