"""六角色验收。仅限全新本机 H2 实训库，会创建模拟挂号、缴费、处方和发药记录。"""
from playwright.sync_api import sync_playwright
import sys, pathlib
out = pathlib.Path('.tools.local/o3-replay')
out.mkdir(exist_ok=True, parents=True)
host = 'http://127.0.0.1:15783'
if sys.argv[1:] != ['--fresh-h2']:
    raise SystemExit('仅限空白 H2 实训实例。确认本机 15783 对应新启动的 test 配置后加 --fresh-h2。')
with sync_playwright() as w:
    browser = w.chromium.launch(channel='msedge', headless=True)
    p = browser.new_page(viewport={'width': 1600, 'height': 980}, locale='zh-CN')
    errors = []
    p.on('pageerror', lambda e: errors.append(str(e)))
    seen = []
    p.on('response', lambda r: seen.append((r.status, r.url.split('?')[0])) if '/api/' in r.url else None)
    p.on('dialog', lambda d: d.accept())
    p.set_default_timeout(6000)

    def api(path, data=None, account='cashier1'):
        if account not in tokens:
            tokens[account] = p.request.post(host + '/api/v1/auth/login', data={'username': account, 'password': '123456'}).json()['data']['token']
        res = p.request.fetch(host + '/api/v1' + path, method='GET' if data is None else 'POST', data=data, headers={'Authorization': 'Bearer ' + tokens[account]})
        assert res.ok, (path, res.status, res.text()[:120])
        return res.json()['data']
    tokens = {}

    def click(name):
        p.get_by_role('button', name=name, exact=True).first.click()

    def tool(name):
        p.locator('.toolrail').get_by_title(name, exact=True).click()

    def goto(path):
        p.goto(host + path)
        p.wait_for_load_state('networkidle')

    def login(role):
        p.evaluate('sessionStorage.clear()')
        goto('/')
        click(role)
        click('登录系统')
        p.locator('.o3').wait_for()
        p.wait_for_load_state('networkidle')
        print(role, p.locator('nav').inner_text().replace('\n', ' '), flush=True)

    def snap(name, full=False):
        p.wait_for_timeout(650)
        assert p.evaluate('document.documentElement.scrollWidth<=innerWidth+1'), (name, p.evaluate('document.documentElement.scrollWidth'))
        p.screenshot(path=str(out / (name + '.png')), full_page=full)

    def wait(s):
        p.get_by_text(s, exact=False).first.wait_for()

    def setup():
        import secrets
        for dept in (3, 4, 5, 6):
            phone = f'1390000086{dept}'
            secret = secrets.token_hex(12)
            staff = api('/auth/signup', {'phone':phone,'password':secret,'role':'TECH','realName':'实训医技'}, 'admin')
            api(f"/admin/users/{staff['id']}/review", {'approve':True,'deptId':dept}, 'admin')
            tokens[phone] = p.request.post(host + '/api/v1/auth/login', data={'username':phone,'password':secret}).json()['data']['token']
            api('/scheduling/tech/duty', {'onDuty':True}, phone)
        assert api('/analytics/overview', account='admin')['registrations'] == 0
        assert not api('/doctor/queue', account='dr_zhang') and (not api('/doctor/current-consultation', account='dr_zhang'))
        for i in range(4):
            pid = i if i else api('/patients', {'name': '方演示', 'gender': 'FEMALE', 'allergyTags': '花粉'})['id']
            reg = api('/registrations', {'patientId': pid, 'scheduleId': 1})
            bill = next((b for b in api('/billing/pending') if b['regId'] == reg['id']))
            api('/billing/' + str(bill['id']) + '/pay', {'payMethod': 'MOCK_CASH'})
            path = '/doctor/registrations/' + str(reg['id'])
            if not i:
                api(path + '/call', {}, 'dr_zhang')
                api(path + '/finish', {}, 'dr_zhang')
            if i == 3:
                api(path + '/priority', {'priority': 'PRIORITY'}, 'dr_zhang')

    def test():
        goto('/')
        setup()
        login('医生')
        wait('候诊总表')
        click('叫号')
        wait('完成接诊')
        tool('问诊病历')
        chief = p.get_by_placeholder('记录患者自述')
        chief.fill('咳嗽两天，伴发热')
        tool('生命体征录入')
        for loc, val in zip(p.locator('.pair input').all(), [37.8, 121, 78, 91, 97, 18]):
            loc.fill(str(val))
        # 保存体征触发同一挂号的全景刷新，不能覆盖未提交的主诉。
        with p.expect_response(lambda r: r.request.method == 'GET' and r.url.endswith('/vitals')) as refresh:
            click('保存体征')
        assert refresh.value.ok
        wait('体征已保存')
        tool('AI 智能助手')
        p.locator('.drawer:visible textarea').fill('咳嗽两天，伴发热')
        click('生成预问诊摘要')
        wait('分诊建议')
        tool('问诊病历')
        assert chief.input_value() == '咳嗽两天，伴发热'
        click('AI 生成 SOAP 草稿')
        wait('已复核草稿')
        p.locator('.drawer:visible textarea').nth(2).fill('咳嗽原因待查（教学演示）')
        p.locator('.drawer:visible input[type=checkbox]').check()
        p.locator('.drawer:visible').get_by_title('最小化').click()
        tool('问诊病历')
        assert p.locator('.drawer:visible textarea').nth(2).input_value().startswith('咳嗽')
        click('保存病历')
        wait('病历已保存')
        tool('前置审方预检')
        click('过敏阻断')
        click('审方预检')
        wait('禁止开具')
        tool('医嘱篮')
        click('添加药品')
        p.get_by_placeholder('请填写用法用量').fill('实训演示')
        click('提交处方')
        p.locator('dialog.blocked[open]').wait_for()
        snap('blocked')
        click('返回修改处方')
        p.locator('.drawer:visible').get_by_label('选择药品').select_option('3')
        p.get_by_placeholder('请填写用法用量').fill('实训演示，须医生核对')
        click('提交处方')
        wait('处方已开具')
        for name in ('空腹血常规与生化','腹部彩色B超','胸部高分辨率CT','常规十二导联心电图'):
            p.locator('.drawer:visible').get_by_role('checkbox',name=name).check()
        click('提交检查并规划路线')
        wait('检查已开单')
        wait('传统 124 分钟')
        goto('/patients/1/chart')
        wait('转入检查')
        tool('问诊病历')
        wait('开方于')
        snap('chart')
        click('返回服务队列')
        wait('继续接诊')
        snap('queue')
        click('继续接诊')
        wait('转入检查')
        tool('问诊病历')
        p.set_viewport_size({'width': 390, 'height': 844})
        snap('mobile-drawer')
        tool('问诊病历')
        snap('mobile-chart')
        p.set_viewport_size({'width': 1600, 'height': 980})
        goto('/patients/1/chart')
        wait('转入检查')
        click('转入检查')
        wait('候诊总表')
        click('周嘉禾')
        p.locator('.banner .risk').wait_for()
        assert '咳嗽' not in p.locator('body').inner_text()
        login('药师')
        click('处方审方')
        click('审核通过')
        wait('药费账单已生成')
        login('收费员')
        click('收费结算')
        for _ in range(2):
            with p.expect_response(lambda r: r.url.endswith('/pay') and r.ok):
                click('缴费')
            p.wait_for_load_state('networkidle')
        wait('565.80')
        snap('billing')
        login('药师')
        click('药房发药')
        wait('待发处方复核')
        snap('pharmacy')
        with p.expect_response(lambda r: r.url.endswith('/dispense') and r.ok):
            click('确认发药')
        p.wait_for_load_state('networkidle')
        assert next((d for d in api('/pharmacy/drugs', account='pharm1') if d['id'] == 3))['stockQty'] == 79
        login('医生')
        click('运营指挥台')
        wait('运营决策指挥台')
        p.wait_for_load_state('networkidle')
        assert not any(('daily-revenue' in u for _, u in seen))
        login('收费员')
        goto('/patients/1/chart')
        wait('无权查看此档案')
        login('患者')
        goto('/patients/2/chart')
        wait('无权查看此档案')
        goto('/patients/1/chart')
        wait('患者概览')
        wait('已发药')
        assert p.locator('.toolrail').count() == 0
        login('管理员')
        click('处方审方')
        click('开始预检')
        wait('阻断开方')
        snap('audit')
        click('检查调度')
        p.locator('.floor-plan').wait_for()
        assert p.get_by_role('img',name='传统顺序 157 分钟，智能调度 117 分钟').count() == 1
        snap('route', True)
        click('运营指挥台')
        wait('运营决策指挥台')
        p.wait_for_load_state('networkidle')
        wait('565.80')
        summary = api('/analytics/overview', account='admin')
        assert summary['revenue'] == 565.80 and summary['blocked'] == 1
        snap('analytics', True)
        p.set_viewport_size({'width': 866, 'height': 1050})
        snap('analytics-866', True)
        box = p.locator('.ana-chart-congestion').bounding_box()
        text = p.locator('.ana-chart-congestion svg text').filter(has_text='排队人数').first.bounding_box()
        assert text['x'] + text['width'] <= box['x'] + box['width'], (box, text)
        click('重置早高峰')
        wait('确认恢复演示场景')
        click('取消')
        p.set_viewport_size({'width': 1600, 'height': 980})
        click('系统管理')
        wait('dr_zhang')
        p.get_by_title('全局患者快搜').click()
        p.get_by_placeholder('姓名、就诊卡号或手机号').fill('P20261227003')
        p.locator('.search-row').filter(has_text='林远航').click()
        p.locator('.banner .risk').wait_for()
        assert '152↑' in p.locator('.banner').inner_text()
        p.get_by_title('快速建档').click()
        wait('保存档案')
        p.locator('.pf-stack form').filter(has_text='保存档案').locator('input').first.fill('测试建档')
        click('保存档案')
        wait('建档成功')
        login('患者')
        click('立即挂号')
        wait('挂号成功')
        p.get_by_role('button', name='退号', exact=True).first.click()
        click('确定退号')
        wait('已退号')
    try:
        test()
        assert not errors, errors
        assert [(status, url) for status, url in seen if status >= 400] == [
            (422, host + '/api/v1/doctor/prescriptions')
        ]
        print('OK', len(seen), 'requests', [(s, u) for s, u in seen if s >= 400])
    except Exception:
        print(p.locator('body').inner_text()[:1000], errors, seen[-5:])
        p.screenshot(path='.tools.local/o3-fail.png')
        raise
    finally:
        browser.close()
