// Driven by the local alarm only. Work on visible controls in the current school page.
// Do not read credentials, identifiers, coordinates, addresses or private page state.
(function(read, action, today, clock, expected, issued) {
    'use strict';
    if (location.origin !== 'https://zhxg.csu.edu.cn' || !/^\/znzhxgpt_h5\/(?:index\.html)?$/.test(location.pathname)) return null;
    const route = location.hash.split('?')[0];
    const state = read(false,today);
    if(!state) return null;
    if(route==='#/pages/home/index' && state.page==='home') return state;
    if(route!=='#/ywViews/qxjlfx/dk/index') return null;
    const visible = e => !!e && !!e.getClientRects().length && getComputedStyle(e).visibility!=='hidden' && getComputedStyle(e).display!=='none';
    const nodes = (el,sel) => Array.from(el.querySelectorAll(sel)).filter(visible);
    const one = (el,sel) => {const all=nodes(el,sel);return all.length===1?all[0]:null};
    const text = e => (e&&e.innerText||'').replace(/\s+/g,'');
    const panel=one(document,'.dk-index');
    if(!panel)return null;
    const title=text(one(panel,'.bottom_bar .title.active'));
    const tabs=nodes(panel,'.bottom_bar .bottom_item');
    const stats=tabs.find(e=>text(e)==='统计'),punch=tabs.find(e=>text(e)==='打卡');
    const allowedTabs=tabs.length===2&&stats&&punch;
    const now=Date.now();
    const fresh=now>=issued-1000&&now-issued<4500&&new Date(now+8*3600000).toISOString().slice(0,10)===today;
    const notice=nodes(document,'.uni-toast__content,.uni-modal__bd,.u-toast__content,.uni-toast_text,.uni-toast__text,.uni-simple-toast__text').map(text);
    if(notice.some(v=>/打卡失败|未能打卡|提交失败/.test(v)))state.error='DENIED';
    if(notice.some(v=>/不在.*范围/.test(v)))state.error='OUTSIDE';
    if(notice.some(v=>/定位失败|获取不到定位|定位超时|定位权限|请打开定位/.test(v)))state.error='LOCATION';
    const blocking=nodes(document,'.uni-modal,.uni-mask,.common-popup__body,[role=dialog],.nx-popup .common-popup__footer').length>0;
    if(state.page==='calendar'&&title==='统计'){
        const section=one(panel,'.kqtj-container');
        if(!section)return null;
        const cell=one(section,'.calendar-section .date-cell--selected:not(.date-cell--prefix):not(.date-cell--empty)');
        const records=nodes(section,'.timeline-item');
        const correct=cell&&+text(one(cell,'.date-num'))===Number(today.slice(-2))&&records.length===1&&
            text(one(records[0],'.record-type'))==='校内住宿打卡';
        state.personal=!!correct;
        state.pending=!!(correct&&state.result==='pending'&&text(one(records[0],'.record-time--pending'))==='待打卡');
        if(action==='back'&&state.pending&&allowedTabs&&fresh&&!blocking&&!state.error){
            punch.click();state.returned=true;
        }
        return state;
    }
    if(state.page!=='duty'||title!=='打卡')return state;
    const body=one(panel,'.page_body--punch');
    if(!body)return null;
    const message=text(one(body,'.punch-dange-tip'));
    if(/不在.*范围/.test(message))state.error='OUTSIDE';
    if(/获取不到定位|定位失败|请打开定位|定位超时/.test(message)||text(one(body,'.punch-btn-text'))==='获取不到定位')state.error='LOCATION';
    if(text(one(body,'.punch-exempt-tip'))==='生效期内免打卡，无需打卡')state.result='exempt';
    if(text(one(panel,'.success_area .tip1'))==='打卡成功')state.ack=true;
    const area=one(body,'.punch-area');
    const button=area&&one(area,'.punch-circle-inner');
    const ready=area&&button&&allowedTabs&&!blocking&&state.result==='pending'&&!state.error&&!message&&
        !area.matches('.no_through,.punched,.disabled,[aria-disabled=true]')&&
        !button.matches('.disabled,[disabled],[aria-disabled=true]')&&getComputedStyle(button).pointerEvents!=='none'&&
        text(one(button,'.punch-btn-text'))==='立即打卡'&&
        !nodes(body,'.report_btn,.proxy_btn,.punch-exempt-tip').length;
    const period=(state.window||'').split('-');
    state.ready=!!(ready&&period.length===2&&period[0]<=clock&&clock<period[1]);
    if(action==='stats'&&allowedTabs&&!blocking&&fresh){stats.click();state.switched=true;}
    if(action==='submit'&&state.ready&&expected===state.window&&fresh){
        const instant=new Date(now+8*3600000).toISOString().slice(11,16);
        if(instant>=period[0]&&instant<period[1]){
            button.click();
            state.clicked=true;
        }
    }
    return state;
})
