// Read only the current CSU page. Never inspect login forms, cookies, messages or storage.
// The only page control this adapter can activate is the visible bottom tab named 统计.
(function (showCalendar, isoDate) {
    'use strict';
    if (location.origin !== 'https://zhxg.csu.edu.cn' || !/^\/znzhxgpt_h5\/(?:index\.html)?$/.test(location.pathname)) return null;
    const route = location.hash.split('?')[0];
    const value = e => (e && e.innerText || '').replace(/\s+/g, '');
    const visible = e => e && e.getClientRects().length && getComputedStyle(e).visibility !== 'hidden';
    if (route === '#/pages/home/index') {
        const tabs = document.querySelector('.custom-tabbar');
        return visible(tabs) && value(tabs).includes('服务大厅') ? {page:'home'} : null;
    }
    if (route !== '#/ywViews/qxjlfx/dk/index') return null;
    const panel = Array.from(document.querySelectorAll('.dk-index')).find(visible);
    if (!panel) return null;
    const text = sel => value(panel.querySelector(sel));
    const tab = text('.bottom_bar .title.active');
    if (tab === '打卡' && visible(panel.querySelector('.page_body--punch'))) {
        const period = text('.time-pill-value').replace(/[—–~至～]/g, '-');
        const window = /^\d\d:\d\d-\d\d:\d\d$/.test(period) ? period : '';
        const button = text('.punch-btn-text'), note = text('.punch-dange-tip');
        const state = [button, note];
        const has = (...exact) => state.some(s=>exact.includes(s));
        let result = '';
        if (has('今日已打卡','打卡成功','已打卡','已完成打卡','打卡已完成')) result='done';
        else if (has('未到打卡时间','打卡尚未开始','暂未开始打卡')) result='early';
        else if (has('打卡已结束','已过打卡时间','打卡时间已结束')) result='closed';
        else if (has('今日无需打卡','无需打卡','今日免打卡','您无需打卡','生效期内免打卡，无需打卡')) result='exempt';
        else if (has('立即打卡','点击打卡','待打卡','去打卡','请打卡')) result='pending';
        else if (has('暂不可打卡','不可打卡','当前不可打卡','当前没有打卡事项')) result='unavailable';
        const data = {page:'duty',window,result};
        if (showCalendar && (window || result && result!=='unavailable')) {
            const tabs = Array.from(panel.querySelectorAll('.bottom_bar .bottom_item')).filter(visible);
            const stat = tabs.filter(e=>value(e)==='统计' && value(e.querySelector('.title'))==='统计');
            if (stat.length===1 && tabs.length===2 && tabs.some(e=>value(e)==='打卡')) {
                stat[0].click();
                data.switched=true;
            }
        }
        return data;
    }
    const section = panel.querySelector('.kqtj-container');
    if (tab !== '统计' || !visible(section)) return null;
    const calendar = section.querySelector('.calendar-section');
    if (!visible(calendar)) return {page:'calendar'};
    const dates = Array.from(calendar.querySelectorAll('.date-pickers .picker-item')).map(value);
    const today = isoDate.split('-').map(Number);
    if (dates.length!==2 || +dates[0].replace(/年$/,'')!==today[0] || +dates[1].replace(/月$/,'')!==today[1]) return {page:'other'};
    const cells = Array.from(calendar.querySelectorAll('.date-cell')).filter(c=>!c.classList.contains('date-cell--prefix') &&
       !c.classList.contains('date-cell--empty') && +value(c.querySelector('.date-num'))===today[2]);
    if (cells.length!==1 || !visible(cells[0])) return {page:'calendar'};
    const cell=cells[0];
    let result='';
    if (cell.querySelector('.date-dot--normal,.date-dot--unlimited')) result='done';
    else if (cell.querySelector('.date-dot--proxy')) result='confirmed';
    else if (cell.querySelector('.date-dot--leave')) result='leave';
    else if (cell.querySelector('.date-dot--abnormal')) result='abnormal';
    else if (cell.classList.contains('date-cell--selected')){
        const records=Array.from(section.querySelectorAll('.timeline-item')).filter(e=>
            visible(e) && value(e.querySelector('.record-type'))==='校内住宿打卡');
        if (records.length===1 && value(records[0].querySelector('.record-time--pending'))==='待打卡') result='pending';
    }
    let days=-1;
    for (const item of section.querySelectorAll('.stat-item')){
        const label=value(item.querySelector('.stat-label'));
        const count=value(item.querySelector('.stat-value'));
        if (label==='实际打卡(天)' && /^\d{1,2}$/.test(count)) days=+count;
    }
    return {page:'calendar',result,days};
})
