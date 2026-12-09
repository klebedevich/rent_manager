import json, os
from pathlib import Path
from playwright.sync_api import sync_playwright
root=Path(__file__).resolve().parents[1]; static=root/'src/main/resources/static'
def contract(id,number,tenant,base,date,paid):
 return dict(id=id,number=number,tenant=tenant,property='Помещение 120 м²',employee='Сотрудник А' if id!='07' else 'Сотрудник Б',signed='2025-12-15' if id=='12' else '2024-11-23',suggestedDate=date,reviewDate=None if id=='12' else date,baseRent=base,indexPercent=8 if id=='12' else 6,revenuePercent=5 if id=='12' else 0,revenueThreshold=3000000,revenue=3450000 if id=='12' else None,revenueDate='2026-09-01' if id=='12' else None,initialPaid=base if paid=='PAID' else 0,paymentsByMonth={},penalty='Пеня 0,1% в день',terms='Демонстрационный договор. П. 4.2 — индексация +8%. П. 4.3 — повышение +5%.',completedReviews=[],proposedRent=None,draft=None)
def payment(accrued, paid):
    return dict(accrued=accrued, paid=paid, balance=accrued-paid,
                status='PAID' if accrued == paid else 'PARTIAL' if paid else 'UNPAID')

def row(c):
    rent = payment(c['baseRent'], c.pop('initialPaid'))
    utilities = None if c['id'] == '07' else payment(10000, 10000)
    return dict(contract=c, reminder=False, days=13, needRevenue=c['id']=='12', needUtilities=c['id'] in ('12','07'),
                needRent=c['id']=='12', rentOverdue=c['id']=='07', reviewOverdue=False,
                latestReview=None, effectiveRent=c['baseRent'], rentPayment=rent, utilitiesPayment=utilities)

s=dict(today='2026-12-02', paymentPeriod='2026-12', noticeDays=14,
       contracts=[row(contract('07','07-АР/2024','ИП Орлов (образец)',95000,'2027-11-23','UNPAID')),
                  row(contract('03','03-АР/2024','ООО «Гелиос»',120000,'2027-03-10','PAID'))])
def route(url,raw):
 u=url.split('/api/')[-1]; raw=raw or ''; data=json.loads(raw) if raw.startswith('{') else {}; 
 if u=='upload':s['contracts'].insert(0,row(contract('12','12-АР/2025','ООО «Ромашка»',150000,'2026-12-15','PAID')))
 elif u.endswith('/schedule'):
  x=s['contracts'][0];x['contract']['reviewDate']=data['date'];x['reminder']=True
 elif u.endswith('/calculate'):
  x=s['contracts'][0];x.update(needRevenue=False,needRent=False,needUtilities=False, rentPayment=payment(150000,float(data['rentPaid'])), utilitiesPayment=payment(float(data['utilitiesAccrued']),float(data['utilitiesPaid'])));x['contract'].update(oldRent=150000,indexedRent=162000,algorithmRent=170100,proposedRent=170100,revenue=float(data['revenue']),draft='Уважаемый арендатор ООО «Ромашка»!\n\nСообщаем, что с 2026-12-15 арендная плата по договору №12-АР/2025 составит 170100.00 руб. в месяц.\nОснование: п. 4.2 и, если применимо, п. 4.3 договора. Прежняя ставка: 150000.00 руб.\n\nС уважением, управляющая компания.')
 elif u.endswith('/confirm'):
  x = s['contracts'][0]
  c = x['contract']
  terms = {key: c[key] for key in ('baseRent', 'indexPercent', 'revenuePercent', 'revenueThreshold')}
  result = dict(reviewDate=c['reviewDate'], approvedOn=s['today'], terms=terms, revenue=c['revenue'],
                indexedRent=c['indexedRent'], algorithmRent=c['algorithmRent'], rate=c['proposedRent'], draft=data['draft'])
  c['completedReviews'].append(result)
  c.update(reviewDate='2027-12-15', baseRent=result['rate'], proposedRent=None, draft=None)
  x.update(latestReview=result, reminder=False)
 return s
with sync_playwright() as p:
 b=p.chromium.launch(executable_path=os.environ.get('RENT_BROWSER'),headless=True,args=['--no-sandbox']);page=b.new_page(viewport={'width':1440,'height':1000},locale='ru-RU');errors=[];page.on('pageerror',lambda e: errors.append(str(e)));page.expose_function('mockApi',route); html=(static/'index.html').read_text().replace('<link rel="stylesheet" href="style.css?v=1.2.1">','<style>'+(static/'style.css').read_text()+'</style>').replace('<script src="app.js?v=1.2.1" defer></script>','<script>window.fetch=async (url,opts={})=>({ok:true,json:async()=>await window.mockApi(url,typeof opts.body==="string"?opts.body:"")});</script><script>'+(static/'app.js').read_text()+'</script>');page.route('http://rent.test/', lambda request: request.fulfill(content_type='text/html; charset=utf-8', body=html));page.goto('http://rent.test/');page.get_by_role('heading',name='Загрузка договора',exact=True).wait_for();page.locator('input[type=file]').set_input_files(static/'contract-12.pdf');page.get_by_role('button',name='Загрузить и извлечь условия').click();page.get_by_text('Условия проверены — к дате').wait_for();
 preview=root/'checks/out/preview';preview.mkdir(parents=True,exist_ok=True)
 page.screenshot(path=str(preview/'01-upload.png'),full_page=True);page.get_by_role('button',name='Условия проверены — к дате').click();page.get_by_role('button',name='Зафиксировать дату').click();page.get_by_text('До пересчёта осталось 13 дн.',exact=False).wait_for();page.screenshot(path=str(preview/'02-schedule.png'),full_page=True);page.get_by_role('button',name='Перейти к запросу данных').click();page.get_by_role('button',name='Сохранить данные и рассчитать').wait_for();page.locator('[name=rentPaid]').fill('12000');page.screenshot(path=str(preview/'03-data.png'),full_page=True);page.get_by_role('button',name='Сохранить данные и рассчитать').click();page.get_by_text('Ожидание подтверждения сотрудника.',exact=False).wait_for();page.screenshot(path=str(preview/'04-calculation.png'),full_page=True);page.get_by_role('button',name='Подтвердить расчёт и письмо').click();page.get_by_text('Подтверждено сотрудником',exact=False).wait_for();page.get_by_role('button',name='Перейти к сводке руководителя').click();page.get_by_role('heading',name='Контроль руководителя',exact=True).wait_for();page.screenshot(path=str(preview/'05-manager.png'),full_page=True);assert not errors,errors;print('PASS: browser navigation and five screens using mocked API responses; no JavaScript page errors');b.close()
