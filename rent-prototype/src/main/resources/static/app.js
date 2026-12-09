'use strict';
let state, page=1, selected='12', busy=false;
let inputMode = 'review';
let showTips = localStorage.getItem('rent-tips') !== 'false';
const $=s=>document.querySelector(s);
const esc=v=>String(v??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const money=v=>v==null?'—':new Intl.NumberFormat('ru-RU',{style:'currency',currency:'RUB',minimumFractionDigits:0,maximumFractionDigits:2}).format(v);
const fmt=v=>v?v.split('-').reverse().join('.'):'—';
const status = value => ({PAID: 'Оплачено', PARTIAL: 'Частично оплачено', UNPAID: 'Не оплачено'})[value] || 'Нет данных';
const badge=(s,type='neutral')=>`<span class="tag ${type}">${esc(s)}</span>`;
const btn=(label,action,style='secondary',id='')=>`<button type="button" class="${style}" data-action="${action}" data-id="${esc(id)}">${esc(label)}</button>`;
const kv=items=>`<dl class="kv">${items.map(([a,b])=>`<dt>${esc(a)}</dt><dd>${esc(b)}</dd>`).join('')}</dl>`;
const title=(n,name,desc)=>`<div class="eyebrow ${n===5?'manager-text':''}">КАДР 0${[0,1,3,4,5,6,2][n]} / 06 · ${n===5?'РУКОВОДИТЕЛЬ':'СОТРУДНИК'}</div><h1>${name}</h1><p class="desc">${desc}</p>`;
const actions=body=>`<div class="actions">${body}</div>`;
const active=()=>state.contracts.find(r=>r.contract.id===selected)||state.contracts[0];
const picker=()=>`<label class="field contract-picker">Договор<select id="picker">${state.contracts.map(r=>`<option value="${esc(r.contract.id)}" ${r.contract.id===active().contract.id?'selected':''}>№${esc(r.contract.number)} · ${esc(r.contract.tenant)}</option>`).join('')}</select></label>`;
const path=(id,part)=>`/api/contracts/${encodeURIComponent(id)}/${part}`;
function notify(text,type='good'){ $('#notice').innerHTML=text?`<div class="hint ${type}">${esc(text)}</div>`:''; }
async function api(url,body){ const opts=body===undefined?{}:{method:'POST',...(body instanceof FormData?{body}:{headers:{'Content-Type':'application/json'},body:JSON.stringify(body)})}; const response=await fetch(url,opts); let result; try{result=await response.json()}catch{throw Error('Сервер вернул неожиданный ответ.')} if(!response.ok)throw Error(result.message||result.error||'Ошибка запроса'); return result; }
async function mutate(url,body,after,message){ if(busy)return; busy=true; notify(''); try{state=await api(url,body); if(after)after();render();if(message)notify(message)}catch(e){notify(e.message,'error')}finally{busy=false} }
function changePage(n,id,mode='review'){page=n;if(id)selected=id;inputMode=mode;notify('');render();window.scrollTo(0,0)}
function labelRow(row) {
    const c = row.contract;
    if (!c.reviewDate) return badge('Дата не зафиксирована', 'wait');
    if (row.reviewOverdue) return badge('Срок пересчёта пропущен', 'bad');
    if (c.draft) return badge('Ожидает подтверждения', 'wait');
    if (row.reminder) return badge('Требуется пересчёт', 'wait');
    return badge(row.latestReview ? 'Следующий пересчёт запланирован' : 'Запланировано', 'good');
}

const stepTips = [
    'Скачайте и загрузите тот же PDF. Сверьте карточку с оригиналом. Если значения расходятся, откройте «Редактировать условия договора».',
    'Предложенная дата становится датой пересчёта после сохранения. Меняйте демонстрационную дату слева, чтобы увидеть напоминание.',
    'Введите выручку за период и фактические суммы оплат. Сохранение запускает расчёт по условиям карточки.',
    'Сохранение черновика оставляет расчёт на проверке. Подтверждение утверждает ставку и назначает следующий пересчёт.'
];

function tipsPanel() {
    if (page > stepTips.length) return '';
    return `<details id="step-tips" class="step-tips"${showTips ? ' open' : ''}>
        <summary>Подсказка к шагу</summary><p>${stepTips[page - 1]}</p>
    </details>`;
}
const freq = n=>({1:'ежемесячно',3:'ежеквартально',12:'ежегодно'})[n];
const intervalField=(key,title,n)=>`<label class="field">${title}<select name="${key}">${[1,3,12].map(i=>`<option value="${i}" ${n===i?'selected':''}>${freq(i)}</option>`).join('')}</select></label>`;
const textField=(key,title,value,type='text')=>`<label class="field">${title}<input type="${type}" name="${key}" required maxlength="200" value="${esc(value)}"></label>`;
const lateKU=r=>r.charges.some(x=>x.days>0 && x.balance>0);
function feeInfo(r){
    return r.charges.filter(x=>x.period===state.paymentPeriod||x.total>0).map(x=>
        `<div class="fee"><strong>КУ · ${periodName(x.period)}</strong>
         <div>Оплатить до ${fmt(x.due)} включительно</div>
         ${x.balance && x.days?`Просрочка — ${x.days} дн.`:''}
         <div>Остаток ${money(x.balance)} · Пеня ${money(x.fee)}</div>
         <strong>Итого ${money(x.total)}</strong>
         ${page===3 && x.period<state.paymentPeriod && x.balance>0?`<form class="arrears">
         <input type="hidden" name="period" value="${x.period}">
         ${termsField('utilitiesPaid','Всего оплачено по счёту, ₽',r.contract.paymentsByMonth[x.period].utilities.paid,'0',r.contract.paymentsByMonth[x.period].utilities.accrued)}
         <button>Обновить оплату</button></form>`:''}</div>`).join('');
}
function alerts(){
    const items=[];
    for(const r of state.contracts){
        const c=r.contract;
        const add=(level,message,action='editPayments')=>items.push({level,html:
            `<button class="${['red','orange','blue','yellow'][level]}" data-id="${esc(c.id)}" data-action="${action}">${esc(message)}
            <small>${esc(c.tenant)} · №${esc(c.number)}</small></button>`});
        if(r.reminder) add(r.days<=0?0:r.days<=7?1:2,
            (r.days<0?'Пересчёт просрочен на '+(-r.days)+' дн.':r.days===0?'Пересчёт сегодня':'До пересчёта '+r.days+' дн.')+' · '+fmt(c.reviewDate),'open2');
        if(r.rentOverdue)add(0,'Просрочена оплата аренды');
        for(const x of r.charges) if(x.days && x.balance>0)add(0,'КУ · '+periodName(x.period)+' · долг '+money(x.balance)+' · пеня '+money(x.fee));
        if(r.needRent)add(3,'Внесите оплату аренды за '+periodName(state.paymentPeriod));
        if(r.needUtilities)add(3,'Внесите данные КУ за '+periodName(state.paymentPeriod));
        if(r.needRevenue)add(3,'Укажите выручку за '+r.revenuePeriod);
    }
    $('#count').textContent=items.length;
    $('#alerts').innerHTML='<h2>Уведомления</h2>'+(items.sort((a,b)=>a.level-b.level).map(x=>x.html).join('')||'Нет активных уведомлений');
    $('#date-label').textContent=(state.live?'Сегодня · ':'Демо · ')+fmt(state.today);
}
function closeAlerts(){ $('#alerts').hidden=true; $('#bell').setAttribute('aria-expanded','false'); }
document.addEventListener('click',e=>{
    if(e.target.closest('#bell')){
        $('#alerts').hidden=!$('#alerts').hidden;
        $('#bell').setAttribute('aria-expanded',String(!$('#alerts').hidden));
    }else closeAlerts();
});
document.addEventListener('keydown',e=>{if(e.key==='Escape')closeAlerts()});
$('#today').onclick=()=>mutate('/api/today',{},null,'Установлена текущая дата по Москве.');
function revenueInput(row){
    return termsField('revenue','Выручка за '+esc(row.revenuePeriod)+', ₽',row.needRevenue?'':row.contract.revenue);
}

function render() {
    alerts();
    const tabs=[[1,'Загрузка договора'],[6,'Реестр договоров'],[2,'Сроки пересчёта'],[3,'Запрос данных'],[4,'Расчёт и письмо'],[5,'Контроль руководителя']];
    const nav=tabs.map(([id,name],i)=>`<button class="nav ${id===5?'manager':''} ${page===id?'active':''}" data-action="page" data-id="${id}"><span class="num">0${i+1}</span>${name}</button>`);
    $('#employee-nav').innerHTML=nav.slice(0,5).join('');
    $('#manager-nav').innerHTML=nav[5];
    const clock = $('#clock-form input');
    clock.value = state.today;
    $('#screen').innerHTML = [loadScreen, scheduleScreen, inputScreen, calcScreen, managerScreen, registryScreen][page - 1]();
    if($("#contracts-body"))refreshTable();
    const tips = $('#step-tips');
    tips?.addEventListener('toggle', () => {
        if (tips.isConnected) {
            showTips = tips.open;
            localStorage.setItem('rent-tips', String(showTips));
        }
    });
}
function termsField(name, label, value, min = '0', max = 1000000000000) {
    return `<label class="field">${label}
        <input name="${name}" type="number" min="${min}" max="${max ?? 1000000000000}" step="0.01"
               required value="${esc(value)}">
    </label>`;
}

function loadScreen() {
    const imported = state.contracts.some(row => row.contract.id === '12');
    const row = active();
    const c = row.contract;
    const showCard = imported || selected !== '12';
    const fields = [
        ['Номер', '№' + c.number], ['Арендатор', c.tenant], ['Объект', c.property+' · '+c.area+' м²'],
        ['Дата заключения', fmt(c.signed)], ['Ставка для расчёта', money(c.baseRent) + ' / мес.'],
        ['Индексация', c.indexPercent + '% '+freq(c.indexMonths)],
        ['Повышение от выручки', c.revenuePercent
            ? `+${c.revenuePercent}% при выручке > ${money(c.revenueThreshold)} · ${freq(c.revenueMonths)}` : 'Не предусмотрено'],
        ...(c.penaltyRate?[['Пеня за КУ',c.penaltyRate+'% в день · оплата до '+c.dueDay+'-го числа включительно']]:[]), ['Ближайший пересчёт', fmt(c.reviewDate||c.suggestedDate)]
    ];
    const card = showCard ? `
        <details class="terms-editor"><summary>Редактировать условия договора</summary>
            <form id="terms-form">
                ${textField('number','Номер договора',c.number)}
                ${textField('signed','Дата заключения',c.signed,'date')}
                ${textField('tenant','Арендатор',c.tenant)}
                ${textField('property','Объект',c.property)}
                ${termsField('area','Площадь, м²',c.area,'0.01')}
                ${textField('reviewDate','Ближайший пересчёт',c.reviewDate||c.suggestedDate,'date')}
                ${intervalField('indexMonths','Индексация',c.indexMonths)}
                ${intervalField('revenueMonths','Запрашивать выручку',c.revenueMonths)}
                ${termsField('penaltyRate','Пеня за КУ, % в день (0 — отключить)',c.penaltyRate)}
                <label class="field" id="due-field" ${c.penaltyRate?'':'hidden'}>День оплаты КУ<input name="dueDay" type="number" min="1" max="31" required value="${c.dueDay}"></label>
                ${termsField('baseRent', 'Ставка для пересчёта, ₽/мес.', c.baseRent, '0.01')}
                ${termsField('indexPercent', 'Индексация, %', c.indexPercent)}
                ${termsField('revenuePercent', 'Повышение от выручки, %', c.revenuePercent)}
                ${termsField('revenueThreshold', 'Порог выручки, ₽', c.revenueThreshold)}
                ${c.draft ? '<p class="quiet">Правки обновят расчёт и шаблон письма.</p>' : ''}
                <button>Сохранить условия</button>
            </form>
        </details>
        ${kv(fields)}
        <details><summary>Исходный текст договора (готовый результат)</summary><pre>${esc(c.terms)}</pre></details>
        ${actions(btn('Условия проверены — к дате', 'open2', '', c.id))}
    ` : '<div class="empty">Здесь появится карточка ООО «Ромашка» после загрузки образца.</div>';
    return title(1, 'Загрузка договора', 'Загрузите демонстрационный скан и проверьте извлечённые условия.') +
        tipsPanel() + `
        <div class="grid">
            <section class="panel">
                <div class="topline"><h2>Исходный документ</h2>${badge('OCR / ИИ (заглушка)', 'stub')}</div>
                <a class="button secondary" href="/contract-12.pdf" download>Скачать образец PDF</a>
                <form id="upload-form">
                    <label class="field">Файл образца<input type="file" name="file" accept="application/pdf,.pdf"
                            required ${imported ? 'disabled' : ''}></label>
                    <button ${imported ? 'disabled' : ''}>Загрузить и извлечь условия</button>
                </form>
                ${imported ? '<p class="quiet">Образец загружен.</p>' : ''}
            </section>
            <section class="panel">
                <div class="topline"><h2>Карточка договора</h2>${badge('ИИ (заглушка)', 'stub')}</div>
                ${card}
            </section>
        </div>
        ${actions(btn('В реестр договоров','page','secondary','6'))}`;
}
function scheduleScreen() {
    const row = active();
    const c = row.contract;
    const dateFields = row.latestReview
        ? [['Последний подтверждённый пересчёт', fmt(row.latestReview.reviewDate)],
            ['Следующий пересчёт', fmt(c.reviewDate)]]
        : [['Предлагаемая дата из договора', fmt(c.suggestedDate)], ['Зафиксированная дата', fmt(c.reviewDate)]];

    let notice = '';
    if (row.reminder) {
        const timing = row.days < 0 ? 'Срок пересчёта пропущен на ' + (-row.days) + ' дн.'
            : row.days === 0 ? 'Сегодня срок пересчёта.' : 'До пересчёта осталось ' + row.days + ' дн.';
        notice = `
            <div class="hint warn">${timing} ${c.draft ? 'Черновик уже подготовлен.' : 'Проверьте необходимые данные.'}</div>
            ${actions(c.draft ? btn('Перейти к расчёту и письму', 'open4', '', c.id)
                : btn('Перейти к запросу данных', 'open3', '', c.id))}`;
    } else if (c.reviewDate) {
        notice = `<p class="quiet">Напоминание появится за ${state.noticeDays} дней до указанной даты.</p>`;
    }

    return title(2, 'Дата пересчёта и напоминания', 'Зафиксируйте дату пересчёта или проверьте срок следующего цикла.') +
        tipsPanel() + picker() + `
        <section class="panel">
            <div class="topline"><h2>Дата по договору №${esc(c.number)}</h2>${labelRow(row)}</div>
            ${kv(dateFields)}
            <form id="schedule-form">
                <label class="field">Дата необходимого пересчёта
                    <input type="date" name="date" required value="${esc(c.reviewDate || c.suggestedDate)}">
                </label>
                <button>Зафиксировать дату</button>
            </form>
            ${notice}
            ${!row.reminder ? actions(btn('Внести оплату', 'open3', 'secondary', c.id)) : ''}
        </section>
        <section class="panel"><h2>Мои договоры</h2>${contractTable()}</section>`;
}
function paymentBadge(payment) {
    const classes = {PAID: 'good', PARTIAL: 'wait', UNPAID: 'bad'};
    return badge(status(payment?.status), classes[payment?.status] || 'neutral');
}

function periodName(period) {
    const [year, month] = period.split('-').map(Number);
    return new Intl.DateTimeFormat('ru-RU', {month: 'long', year: 'numeric', timeZone: 'UTC'})
        .format(new Date(Date.UTC(year, month - 1, 1)));
}

function paymentLine(payment) {
    if (payment?.accrued == null) return 'Нет данных';
    if (payment.paid == null) return 'К оплате ' + money(payment.accrued) + ' · Нет сведений об оплате';
    return money(payment.paid) + ' из ' + money(payment.accrued);
}

function rentFields(row) {
    const payment = row.rentPayment;
    const previouslyAccrued = payment.accrued !== row.effectiveRent;
    return `
        <fieldset class="payment-fields" data-payment="rent">
            <legend>Арендная плата</legend>
            <label class="field">К оплате за период
                <input value="${esc(money(payment.accrued))}" readonly>
            </label>
            <input type="hidden" name="expectedRentAccrued" data-payment-total value="${esc(payment.accrued)}">
            ${previouslyAccrued ? `<p class="quiet">Действующая ставка ${money(row.effectiveRent)}.
                Начисление за этот месяц уже зафиксировано.</p>` : ''}
            ${termsField('rentPaid', 'Оплачено аренды, ₽', payment.paid, '0', payment.accrued)}
            <p class="payment-balance" aria-live="polite">Остаток <strong data-payment-balance>${money(payment.balance)}</strong></p>
        </fieldset>`;
}

function utilitiesFields(row) {
    const payment = row.utilitiesPayment;
    const previous = row.contract.previousUtilitiesStatus;
    return `
        <fieldset class="payment-fields" data-payment="utilities">
            <legend>Коммунальные услуги</legend><p class="quiet">Срок — до ${row.contract.dueDay}-го числа включительно. Пеня ${row.contract.penaltyRate}% в день. Укажите общую оплаченную сумму.</p>
            ${termsField('utilitiesAccrued', 'Сумма по счёту КУ, ₽', payment?.accrued)}
            ${termsField('utilitiesPaid', 'Оплачено за КУ, ₽', payment?.paid, '0', payment?.accrued)}
            ${!payment && previous ? `<p class="quiet">Прежняя отметка от ${fmt(row.contract.previousUtilitiesDate)}: ${status(previous)}.
                Она сохранена без суммы. Укажите данные по счёту.</p>` : ''}
            <p class="payment-balance" aria-live="polite">Остаток <strong data-payment-balance>${money(payment?.balance)}</strong></p>
        </fieldset>`;
}

function previousPayments(contract) {
    const saved = Object.entries(contract.paymentsByMonth).filter(([period]) => period < state.paymentPeriod);
    if (!saved.length) return '';
    const rows = saved.reverse().map(([period, payments]) => `
        <tr><td>${periodName(period)}</td><td>${paymentLine(payments.rent)}</td>
            ${contract.penaltyRate?'<td>'+paymentLine(payments.utilities)+'</td>':''}</tr>`).join('');
    return `<details><summary>Оплаты за прошлые месяцы</summary>
        <div class="tablewrap"><table>
            <thead><tr><th>Месяц</th><th>Аренда</th>${contract.penaltyRate?'<th>КУ</th>':''}</tr></thead>
            <tbody>${rows}</tbody>
        </table></div>
    </details>`;
}

function inputScreen() {
    const row = active();
    const c = row.contract;
    const paymentForm = inputMode === 'payments' || (!row.reminder && inputMode !== 'edit');
    const editing = inputMode === 'edit';
    let body;
    if (paymentForm) {
        body = `${c.revenuePercent?`<form id="revenue-form">${revenueInput(row)}<button>Сохранить выручку</button></form>`:''}
            <form id="rent-payment-form">
                ${rentFields(row)}
                <button>Сохранить оплату аренды</button>
            </form>
            ${c.penaltyRate?`<form id="utilities-payment-form">
                ${utilitiesFields(row)}
                <button>Сохранить оплату КУ</button>
            </form>`:''}
            ${actions(row.reminder ? btn('Вернуться к расчёту', 'open3', 'secondary', c.id)
                : btn('К дате пересчёта', 'open2', 'secondary', c.id))}`;
    } else if (c.draft && !editing) {
        body = `<div class="hint good">Черновик расчёта уже создан.</div>
            ${actions(btn('Открыть расчёт', 'open4', '', c.id) +
                btn('Изменить исходные данные', 'editInputs', 'secondary', c.id))}`;
    } else {
        const revenue = row.needRevenue || (editing && c.revenuePercent > 0);
        const utilities = c.penaltyRate && (row.needUtilities || editing);
        const rent = row.needRent || editing;
        body = `<form id="inputs-form">
            ${revenue ? revenueInput(row) : ''}
            ${rent ? rentFields(row) : ''}
            ${utilities ? utilitiesFields(row) : ''}
            ${!revenue && !utilities && !rent ? '<p class="quiet">Все данные для расчёта актуальны.</p>' : ''}
            <button>Сохранить данные и рассчитать</button>
        </form>`;
    }
    return title(3, 'Запрос данных', 'Внесите суммы оплат за расчётный месяц и проверьте остаток.') +
        tipsPanel() + picker() + `
        <div class="grid">
            <section class="panel">
                <h2>Данные по договору №${esc(c.number)}</h2>
                <p class="quiet">Расчётный месяц: ${periodName(state.paymentPeriod)}</p>
                ${paymentForm ? '' : btn('Внести оплату отдельно', 'editPayments', 'secondary', c.id)}
                ${body}
            </section>
            <section class="panel">
                <h2>Последние сведения</h2>
                ${kv([
                    ...(c.revenuePercent?[['Выручка за '+row.revenuePeriod,row.needRevenue?'Нет данных':money(c.revenue)]]:[]),
                    ['Действующая ставка', money(row.effectiveRent)],
                    ['Аренда за месяц', paymentLine(row.rentPayment)],
                    ...(c.penaltyRate?[['КУ за месяц',paymentLine(row.utilitiesPayment)]]:[])
                ])}
                ${feeInfo(row)}${previousPayments(c)}
            </section>
        </div>`;
}

function updatePaymentBalance(fieldset) {
    const rent = fieldset.dataset.payment === 'rent';
    const total = fieldset.querySelector(rent ? '[data-payment-total]' : '[name=utilitiesAccrued]');
    const paid = fieldset.querySelector(rent ? '[name=rentPaid]' : '[name=utilitiesPaid]');
    if (!rent) paid.max = total.value;
    const hasAmounts = total.value !== '' && paid.value !== '' && total.validity.valid && paid.validity.valid;
    const balance = hasAmounts ? (Math.round(Number(total.value) * 100) - Math.round(Number(paid.value) * 100)) / 100 : null;
    fieldset.querySelector('[data-payment-balance]').textContent = money(balance);
}
function calcScreen() {
    const row = active();
    const c = row.contract;
    const completed = c.draft ? null : row.latestReview;
    const calculation = completed ? {
        ...completed.terms, ...completed, oldRent: completed.terms.baseRent, proposedRent: completed.rate
    } : c;
    const header = title(4, 'Расчёт и письмо', 'Проверьте расчёт и отредактируйте письмо перед подтверждением.') +
        tipsPanel() + `
            <section class="panel">
                <h2>Договоры с актуальными данными</h2>
                ${contractTable()}
            </section>
        ` + picker();
    if (!calculation.draft) {
        return header + `<section class="panel">
            <div class="empty">Расчёт пока не выполнен. Зафиксируйте дату и заполните запрошенные данные.</div>
            ${actions(btn('К запросу данных', 'open3', '', c.id))}
        </section>`;
    }

    const {baseRent, indexPercent, revenuePercent, revenueThreshold, revenue,
        indexedRent, algorithmRent, proposedRent, reviewDate, correction, draft} = calculation;
    const revenueIncrease = revenuePercent > 0;
    const fields = [
        ['Прежняя ставка', money(baseRent)], ['Индексация +' + indexPercent + '%', money(indexedRent)],
        ['Выручка за период', revenueIncrease ? money(revenue) : 'Не требуется'],
        ['Условие повышения', revenueIncrease
            ? (revenue > revenueThreshold ? 'Выручка выше порога: +' + revenuePercent + '%'
                : 'Порог не превышен: +0%') : 'Не предусмотрено'],
        ['Результат алгоритма', money(algorithmRent)],
        ['Основание', revenueIncrease ? 'П. 4.2 и 4.3 договора' : 'П. 4.2 договора']
    ];
    const adjustForm = `
        <details><summary>Скорректировать расчёт вручную</summary>
            <form id="adjust-form">
                ${termsField('amount', 'Уточнённая сумма, ₽', proposedRent, '0.01')}
                <label class="field">Причина<input name="reason" maxlength="300" required></label>
                <p class="quiet">Черновик будет сформирован заново.</p>
                <button class="secondary">Применить корректировку</button>
            </form>
        </details>
        ${actions(btn('Изменить исходные данные', 'editInputs', 'secondary', c.id))}`;
    const completedNotice = completed
        ? `Подтверждено сотрудником ${fmt(completed.approvedOn)}. Следующий пересчёт: ${fmt(c.reviewDate)}.
           ${row.reminder ? actions(btn('К новому пересчёту', 'open3', '', c.id)) : ''}`
        : 'Ожидание подтверждения сотрудника. Новая ставка пока не утверждена.';

    return header + `
        <div class="hint ${completed ? 'good' : 'warn'}">${completedNotice}</div>
        <div class="grid">
            <section class="panel">
                <div class="topline"><h2>Расчёт по договору №${esc(c.number)}</h2>${badge('Алгоритм', 'good')}</div>
                ${kv(fields)}
                <div class="big-result">${completed ? 'Утверждённая' : 'Предлагаемая'} ставка с ${fmt(reviewDate)}
                    <strong>${money(proposedRent)} / мес.</strong>
                </div>
                <p class="quiet">Действующая на демо-дату ставка: ${money(row.effectiveRent)}.</p>
                ${correction ? `<p>Корректировка: ${esc(correction)}</p>` : ''}
                ${completed ? '' : adjustForm}
            </section>
            <section class="panel">
                <div class="topline"><h2>Письмо арендатору</h2>${badge('Шаблон (заглушка)', 'stub')}</div>
                <form id="draft-form">
                    <label class="field">Текст письма
                        <textarea name="draft" maxlength="5000" required ${completed ? 'readonly' : ''}>${esc(draft)}</textarea>
                    </label>
                    ${completed ? actions(btn('Скачать подтверждённое письмо', 'download', 'secondary', c.id))
                        : `<div class="actions">
                            <button class="secondary" name="mode" value="save">Сохранить черновик</button>
                            <button name="mode" value="confirm">Подтвердить расчёт и письмо</button>
                        </div>`}
                </form>
                <div class="external">Отправка арендатору выполняется отдельно через почту.</div>
            </section>
        </div>
        ${actions(btn('Перейти к сводке руководителя', 'page', 'secondary', '5'))}`;
}
function hasOverdue(row) {
    return row.rentOverdue || row.reviewOverdue || lateKU(row);
}

function managerPayment(payment, needsUpdate) {
    if (!payment) return 'Нет данных';
    return `
        <div class="amount"><span class="quiet">Начислено</span> ${money(payment.accrued)}</div>
        <div class="amount"><span class="quiet">Оплачено</span> ${money(payment.paid)}</div>
        <div class="amount"><span class="quiet">Остаток</span> ${money(payment.balance)}</div>
        ${paymentBadge(payment)}
        ${needsUpdate && payment.paid != null ? '<div class="quiet">Нужно обновить</div>' : ''}`;
}

const filters = new Map();
const emptyFilter=()=>({q:'',status:'',key:'',dir:1});
const filter=()=>filters.get(page);
const labels={ready:'Готов к расчёту',overdue:'С просрочкой',date:'Не назначена дата',data:'Нужны данные',debt:'Задолженность',review:'Требуется пересчёт',draft:'На проверке',ok:'Актуален'};
const missing=r=>r.needRevenue||r.needRent||r.needUtilities;
function debt(r){
    const rent=Object.entries(r.contract.paymentsByMonth).reduce((sum,[period,p])=>
        period<=state.paymentPeriod && p.rent?.paid!=null?sum+p.rent.accrued-p.rent.paid:sum,0);
    return Math.round(100*r.charges.reduce((s,x)=>s+x.total,rent))/100;
}
function flags(r){
    const c=r.contract, a=[];
    if(hasOverdue(r))a.push('overdue');
    if(!c.reviewDate)a.push('date');
    if(missing(r))a.push('data');
    if(debt(r)>0)a.push('debt');
    if(r.reminder&&!c.draft)a.push('review');
    if(c.draft)a.push('draft');
    return a.length?a:['ok'];
}
function quick(r){
    const c=r.contract, out=[];
    const add=(name,action)=>out.push(btn(name,action,out.length?'secondary':'',c.id));
    if(!c.reviewDate)add('Назначить дату','open2');
    if(missing(r))add('Внести данные',r.reminder&&!c.draft?'open3':'editPayments');
    if(debt(r)>0)add('Внести оплату','editPayments');
    if(c.draft)add('Проверить расчёт','open4');
    else if(r.reminder)add('Пересчитать','open3');
    add('Открыть договор','card');
    return out.join('');
}
const columns={
    number:['Договор',r=>r.contract.number],tenant:['Арендатор',r=>r.contract.tenant],
    property:['Объект',r=>r.contract.property],rate:['Ставка, ₽',r=>r.effectiveRent],
    date:['Пересчёт',r=>r.contract.reviewDate],debt:['Долг, ₽',debt],
    status:['Статус',r=>tableStatuses(r).map(k=>labels[k]).join(' ')],
    rent:['Аренда',r=>r.rentPayment?.balance],ku:['КУ',r=>r.utilitiesPayment?.balance],
    employee:['Ответственный',r=>r.contract.employee],actions:['Действия']
};
function keys(){
    if (page === 4) return ['number', 'tenant', 'property', 'rate', 'date', 'status', 'actions'];
    return page===5?['number','tenant','property','rent','ku','rate','date','employee','status']:
        page===2?['number','tenant','property','date','status','ku','rent','actions']:
        ['number','tenant','property','rate','date','debt','status','actions'];
}
function cells(r){
    const c=r.contract;
    const rate=c.proposedRent??r.latestReview?.rate;
    return {
        number:'№'+esc(c.number), tenant:esc(c.tenant), property:esc(c.property)+'<div class="quiet">'+esc(c.area)+' м²</div>',
        date:fmt(c.reviewDate), employee:esc(c.employee),
        debt:money(debt(r))+(r.needRent||r.needUtilities?'<div class="quiet">Данные неполные</div>':''),
        rate:money(r.effectiveRent)+(page===5&&rate!=null?'<div class="quiet">'+(c.draft?'Черновик':'Утверждена')+' · '+money(rate)+'</div>':''),
        status:tableStatuses(r).map(k=>badge(labels[k],['ok','ready'].includes(k)?'good':['debt','overdue'].includes(k)?'bad':'wait')).join(' '),
        rent:page===5?managerPayment(r.rentPayment,r.needRent):paymentBadge(r.rentPayment),
        ku:!c.penaltyRate?'—':page===5?managerPayment(r.utilitiesPayment,r.needUtilities)+feeInfo(r):paymentBadge(r.utilitiesPayment),
        actions:page === 4
            ? (c.draft ? btn('Проверить расчёт', 'open4', 'secondary', c.id) : btn('Рассчитать', 'startCalculation', '', c.id))
            : page===2?btn('Открыть','open2','secondary',c.id):page===5?'':quick(r)
    };
}
const collator=new Intl.Collator('ru',{numeric:true,sensitivity:'base'});
function tableContracts() {
    return page === 4
        ? state.contracts.filter(row => row.contract.reviewDate && !missing(row))
        : state.contracts;
}

function tableStatuses(row) {
    if (page !== 4) return flags(row);
    return row.contract.draft ? ['draft'] : ['ready'];
}

function listRows(){
    const f=filter(),q=f.q.trim().replace(/^№\s*/,'').toLowerCase();
    const rows=tableContracts().filter(r=>{
        const c=r.contract;
        return (!f.status||tableStatuses(r).includes(f.status)) &&
          [c.number,c.tenant,c.property+' '+c.area+' м²'].some(v=>v.toLowerCase().includes(q));
    });
    if(f.key){
        const value=columns[f.key][1];
        rows.sort((a,b)=>{
            const x=value(a),y=value(b);
            if(x==null||y==null)return (x==null)-(y==null);
            return f.dir*(typeof x==='number'?x-y:collator.compare(x,y));
        });
    }
    return rows;
}
function refreshTable(){
    const rows=listRows(), fields=keys(), f=filter();
    $('#found').textContent='Найдено '+rows.length+' из '+tableContracts().length;
    $('#contracts-head').innerHTML=fields.map(k=>{
        const [name,value]=columns[k];
        if(!value)return '<th>'+name+'</th>';
        const dir=f.key===k?f.dir:0;
        const hint=['rent','ku'].includes(k)?'Сортировка по остатку за месяц':'Сортировать по полю «'+name+'»';
        return '<th aria-sort="'+(dir===1?'ascending':dir===-1?'descending':'none')+'"><button title="'+hint+'" data-sort="'+k+'">'+name+(dir===1?' ↑':dir===-1?' ↓':' ↕')+'</button></th>';
    }).join('');
    $('#contracts-body').innerHTML=rows.map(r=>{
        const values=cells(r);
        return '<tr>'+fields.map(k=>'<td class="col-'+k+'">'+values[k]+'</td>').join('')+'</tr>';
    }).join('') || `<tr><td colspan="${fields.length}">${page === 4 && !tableContracts().length
        ? 'Для расчёта назначьте дату пересчёта и заполните данные по договору.'
        : 'Договоры не найдены. Измените условия поиска.'}</td></tr>`;
}
function contractTable(){
    if(!filters.has(page))filters.set(page,emptyFilter());
    const f=filter();
    const statusOptions = Object.entries(labels).filter(([key]) =>
        page === 4 ? key === 'ready' || key === 'draft' : key !== 'ready');
    return `<div class="controls"><label>Поиск<input type="search" id="query" placeholder="Номер, арендатор или объект" value="${esc(f.q)}"></label>
    <label>Статус<select id="status-filter"><option value="">Все договоры</option>
    ${statusOptions.map(([k,v])=>`<option value="${k}" ${f.status===k?'selected':''}>${v}</option>`).join('')}</select></label>
    ${btn('Сбросить фильтры','resetFilters')}</div>
    <p id="found" class="quiet" aria-live="polite"></p>
    <div class="tablewrap"><table class="contracts"><thead><tr id="contracts-head"></tr></thead><tbody id="contracts-body"></tbody></table></div>`;
}
function registryScreen(){
    return title(6,'Реестр договоров','Нажмите на заголовок для сортировки. Долг включает известные остатки аренды, КУ и начисленную пеню.')+
      '<section class="panel">'+contractTable()+'</section>';
}
document.addEventListener('click',e=>{
    const k=e.target.closest('[data-sort]')?.dataset.sort;
    if(!k)return;
    const f=filter();
    f.dir=f.key===k?-f.dir:1; f.key=k; refreshTable();
    document.querySelector('[data-sort="'+k+'"]').focus({preventScroll:true});
});
function managerScreen() {
    const rows = state.contracts;
    const paymentSum = field => rows.reduce((sum, row) => sum + Math.round((row.rentPayment[field] ?? 0) * 100), 0) / 100;
    const unknown = rows.filter(row => row.rentPayment.paid == null).length;
    const overdue = rows.filter(hasOverdue).length;
    const completed = rows.flatMap(row => row.contract.completedReviews);
    const count = completed.length + rows.filter(row => row.reviewOverdue).length;
    const onTime = completed.filter(review => review.approvedOn <= review.reviewDate).length;
    const kpi = count ? `${onTime} из ${count} (${Math.round(onTime / count * 100)}%)` : '—';
    return title(5, 'Контроль руководителя', 'Расчётный месяц: ' + periodName(state.paymentPeriod)) + `
        <div class="stats">
            <div class="stat"><small>Аренда · начислено / оплачено</small>
                <strong>${money(paymentSum('accrued'))} / ${money(paymentSum('paid'))}</strong>
                <span class="tiny">${unknown ? 'Остаток по известным оплатам' : 'Остаток'} ${money(paymentSum('balance'))}
                    ${unknown ? ' · Без данных об оплате: ' + unknown : ''}</span></div>
            <div class="stat"><small>Договоров с просрочкой</small><strong>${overdue}</strong>
                <span class="tiny">Платежи или пересчёт</span></div>
            <div class="stat"><small>Индексаций в срок</small><strong>${kpi}</strong>
                <span class="tiny">Подтверждённые или просроченные циклы</span></div>
        </div>
        <section class="panel"><h2>Сводка по договорам</h2>
            ${contractTable()}
        </section>`;
}
document.addEventListener('click', event => {
    const button = event.target.closest('[data-action]');
    if (!button || busy) return;
    const id = button.dataset.id;
    switch (button.dataset.action) {
        case 'page': changePage(Number(id)); break;
        case 'card': changePage(1, id); break;
        case 'open2': changePage(2, id); break;
        case 'open3': changePage(3, id); break;
        case 'open4': changePage(4, id); break;
        case 'startCalculation':
            mutate(path(id, 'calculate'), {}, () => {
                selected = id;
                inputMode = 'review';
            }, 'Расчёт и черновик письма готовы к проверке.');
            break;
        case 'editInputs': changePage(3, id, 'edit'); break;
        case 'editPayments': changePage(3, id, 'payments'); break;
        case 'resetFilters':
            filters.set(page,emptyFilter());
            $('#query').value=$('#status-filter').value='';
            refreshTable();
            break;
        case 'download': {
            const approved = active().latestReview;
            const url = URL.createObjectURL(new Blob([approved.draft], {type: 'text/plain;charset=utf-8'}));
            const link = document.createElement('a');
            link.href = url;
            link.download = 'letter-' + id + '.txt';
            link.click();
            setTimeout(() => URL.revokeObjectURL(url), 1000);
            break;
        }
    }
});
document.addEventListener('input', event => {
    if(event.target.name==='penaltyRate'){
        const off=Number(event.target.value)===0;
        $('#due-field').hidden=off;
        $('#due-field input').disabled=off;
    }
    const payment = event.target.closest('[data-payment]');
    if (payment) updatePaymentBalance(payment);
    if(event.target.id==='query'){filter().q=event.target.value;refreshTable();}
});
document.addEventListener('change', event => {
    if (event.target.id === 'picker') {
        selected = event.target.value;
        inputMode = 'review';
        notify('');
        render();
    }
    if(event.target.id==='status-filter'){filter().status=event.target.value;refreshTable();}
});
document.addEventListener('submit', event => {
    event.preventDefault();
    if (!state || busy) return;
    const form = event.target;
    const data = new FormData(form);
    const id = active().contract.id;
    if(form.matches('.arrears')) return mutate(path(id,'arrears'),Object.fromEntries(data),null,'Оплата обновлена.');
    switch (form.id) {
        case 'upload-form':
            mutate('/api/upload', data, () => {
                selected = '12';
                page = 1;
            }, 'Договор загружен. Сверьте готовые условия.');
            break;
        case 'clock-form':
            mutate('/api/clock', {date: data.get('date')}, null, 'Демонстрационная дата изменена.');
            break;
        case 'schedule-form': {
            const date = data.get('date');
            if (active().contract.draft && date !== active().contract.reviewDate &&
                !confirm('Изменение даты сбросит черновик. Продолжить?')) return;
            mutate(path(id, 'schedule'), {date}, null, 'Дата пересчёта сохранена.');
            break;
        }
        case 'terms-form': {
            const hadDraft = Boolean(active().contract.draft);
            if (hadDraft && !confirm('Правки условий могут заменить текущий черновик. Продолжить?')) return;
            const terms = Object.fromEntries(data);
            mutate(path(id, 'terms'), terms, () => {
                notify(hadDraft && !active().contract.draft
                    ? 'Условия сохранены. Обновите запрошенные данные для нового расчёта.'
                    : 'Условия договора сохранены.');
            });
            break;
        }
        case 'inputs-form': {
            const inputs = {...Object.fromEntries(data), period: state.paymentPeriod};
            mutate(path(id, 'calculate'), inputs, () => {
                page = 4;
                inputMode = 'review';
            }, 'Расчёт и шаблон подготовлены. Требуется подтверждение.');
            break;
        }
        case 'revenue-form':
            mutate(path(id,'revenue'),Object.fromEntries(data),null,'Выручка сохранена.');
            break;
        case 'rent-payment-form':
        case 'utilities-payment-form':
            mutate(path(id, 'payments'), {...Object.fromEntries(data), period: state.paymentPeriod},
                null, 'Суммы оплаты сохранены.');
            break;
        case 'adjust-form':
            mutate(path(id, 'adjust'), {amount: Number(data.get('amount')), reason: data.get('reason')}, null,
                'Корректировка применена, письмо обновлено.');
            break;
        case 'draft-form': {
            const confirmed = event.submitter?.value === 'confirm';
            const letter = {draft: data.get('draft'), reviewDate: active().contract.reviewDate};
            mutate(path(id, confirmed ? 'confirm' : 'draft'), letter, null,
                confirmed ? 'Расчёт и письмо подтверждены.' : 'Черновик сохранён.');
            break;
        }
    }
});
$('#reset').addEventListener('click', () => {
    if (!state || !confirm('Удалить изменения и восстановить исходные демонстрационные договоры?')) return;
    mutate('/api/reset', {}, () => {
        page = 1;
        selected = '12';
        inputMode = 'review';
        filters.clear();
    }, 'Демонстрация сброшена.');
});
api('/api/state').then(s=>{state=s;render()}).catch(e=>{notify('Не удалось подключиться к Spring Boot: '+e.message,'error');$('#screen').innerHTML='<p>Запустите сервер и обновите страницу.</p>'});
