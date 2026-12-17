/* Only the authenticated student-center timetable is read. This script never executes on the sign-in page. */
(function(q) {
  'use strict';
  if (location.origin !== 'https://bkwsfw.csu.edu.cn' ||
      location.pathname.replace(/\/$/,'') !== '/portal/user-center' || window.top !== window) return {state:'outside'};
  function items(el,selector){return el?Array.prototype.slice.call(el.querySelectorAll(selector)):[];}
  function visible(el){return !!el && el.getClientRects().length>0 && getComputedStyle(el).display!=='none' && getComputedStyle(el).visibility!=='hidden';}
  function text(el){return el && el.innerText ? el.innerText.trim().replace(/\s+/g,' ') : '';}
  if(!document.body) return {state:'wait'};
  var re=/学号\s*[:：]\s*([0-9]{6,20})(?!\d)/g, match,student='',plain=document.body.innerText;
  while((match=re.exec(plain))!==null){
    if(student && student!==match[1])return {state:'owner'};
    student=match[1];
  }
  if(!student)return {state:'wait'};
  if(q.op==='identify')return {state:'ok',student:student};
  if(q.student!==student)return {state:'owner'};
  function result(kind,data){
    var obj=data||{};obj.state=kind;obj.student=student;return obj;
  }
  function activate(el) {
    if(!visible(el)||el.disabled||el.getAttribute('aria-disabled')==='true'||el.classList.contains('disabled')||el.classList.contains('is-disabled'))return false;
    el.scrollIntoView({block:'nearest',inline:'nearest'});el.click();return true;
  }
  var tables=items(document,'table.table-data').filter(function(e){return visible(e)&&text(e.closest('.base-card')).indexOf('个人课表')!==-1;});
  if(tables.length!==1)return result(tables.length?'layout':'wait');
  var grid=tables[0],card=grid.closest('.base-card');
  if(items(card,'.el-loading-mask,[aria-busy="true"]').some(visible))return result('wait');
  var inputs=items(card,'.el-select input').filter(visible);
  if(inputs.length!==2)return result('wait');
  var term=inputs[0].value.trim(), value=inputs[1].value.match(/^第\s*(\d+)\s*周$/);
  if(!term||!value)return result('wait');
  if(term!==q.term)return result('term');
  var week=+value[1];
  if(q.op==='open')return result(week===q.week?'same':activate(inputs[1])?'clicked':'blocked');
  if(q.op==='choose'){
    var choices=items(document,'.el-select-dropdown__item').filter(function(e){return visible(e)&&text(e).replace(/\s+/g,'')==='第'+q.week+'周';});
    if(choices.length!==1)return result('wait');
    return result(activate(choices[0])?'clicked':'blocked');
  }
  if(grid.rows.length<7)return result('wait');
  var heads=Array.prototype.slice.call(grid.rows[0].cells,1).map(text);
  var days=['星期日','星期一','星期二','星期三','星期四','星期五','星期六'];
  if(heads.length!==7||days.some(function(x){return heads.indexOf(x)===-1;}))return result('layout');
  var slots=[],nodes=[];
  for(var i=1;i<=6;i++){
    var row=grid.rows[i],range=text(row.cells[0]);
    if(row.cells.length!==8||range!==['01-02','03-04','05-06','07-08','09-10','11-12'][i-1])return result('layout');
    for(var j=1;j<8;j++){
      var cell=row.cells[j];if(!text(cell))continue;
      var names=items(cell,'.course .sub-text').filter(visible),day=days.indexOf(heads[j-1])||7;
      if(!names.length||names.some(function(e){return !text(e);}))return result('layout');
      names.forEach(function(e){
        slots.push({day:day,range:range,name:text(e)});
        nodes.push(e.closest('.course-wrap')||e);
      });
    }
  }
  if(q.op==='read')return result('ok',{week:week,term:term,slots:slots});
  var slot=slots[q.index],node=nodes[q.index];
  if(!node||week!==q.week||slot.day!==q.day||slot.name!==q.name||slot.range!==q.range)return result('changed');
  if(q.op==='enter'||q.op==='leave'){
    var open=q.op==='enter',target=node.closest('.el-popover__reference')||node.querySelector('.el-popover__reference')||node;
    if(open)target.scrollIntoView({block:'nearest',inline:'nearest'});
    var parts=[target,node.querySelector('.course'),node.querySelector('.course .sub-text'),node].filter(function(e,i,arr){return !!e&&arr.indexOf(e)===i;});
    if(!open)parts.reverse();
    parts.forEach(function(e){
      (open?['mouseover','mouseenter']:['mouseout','mouseleave']).forEach(function(name){
        e.dispatchEvent(new MouseEvent(name,{bubbles:name==='mouseover'||name==='mouseout',relatedTarget:document.body,view:window}));
      });
    });
    return result('clicked');
  }
  if(q.op==='detail'){
    var pop=items(document,'.course-popover').filter(visible);
    for(var n=0;n<pop.length;n++){
      var name=text(pop[n].querySelector('.el-popover__title')),props=Object.create(null);
      items(pop[n],'.row').forEach(function(r){
        var v=text(r).match(/^([^:：]+)[:：](.*)$/);if(v)props[v[1].trim()]=v[2].trim();
      });
      if(name===slot.name&&props['星期']===days[slot.day%7]&&props['节次']===slot.range&&
        typeof props['上课教师']==='string'&&typeof props['上课地点']==='string'){
         return result('ok',{teacher:props['上课教师'],room:props['上课地点']});
      }
    }
    return result('wait');
  }
  return result('layout');
})(__TASK__)
