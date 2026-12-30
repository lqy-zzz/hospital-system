"""在本机 test 实训库创建虚构账号，复测注册、审批和密码重置。"""
from pathlib import Path
import sys
from playwright.sync_api import sync_playwright, expect

if sys.argv[1:] != ['--test-h2']:
    raise SystemExit('仅供本机 H2 演示使用。确认 15783 连接 test 实例后加 --test-h2。')

out = Path('.tools.local/access-replay')
out.mkdir(parents=True, exist_ok=True)
host = 'http://127.0.0.1:15783/'
demo = 'Training8'

with sync_playwright() as w:
    browser = w.chromium.launch(channel='msedge', headless=True)
    errors = []

    def page():
        p = browser.new_page(viewport={'width': 1440, 'height': 880}, locale='zh-CN')
        p.set_default_timeout(5500)
        p.on('pageerror', lambda error: errors.append(str(error)))
        p.goto(host, wait_until='networkidle')
        return p

    def snap(p, name):
        assert p.evaluate('document.documentElement.scrollWidth <= innerWidth')
        p.screenshot(path=out / (name + '.png'), full_page=True)

    def click(p, name):
        p.get_by_role('button', name=name, exact=True).click()

    def login(p, phone, password=demo):
        p.locator('#username').fill(phone)
        p.locator('#password').fill(password)
        click(p, '登录系统')

    def signup(p, phone, role, name):
        click(p, '注册账号')
        p.locator('#role').select_option(role)
        p.locator('#realName').fill(name)
        p.locator('#username').fill(phone)
        p.locator('#password').fill(demo)
        p.locator('#confirm').fill(demo)
        patient = role == 'PATIENT'
        if patient:
            click(p, '获取验证码')
            sms = p.locator('.sms-message strong').inner_text()
            assert len(sms) == 6 and sms.isdigit()
            expect(p.locator('.sms-send')).to_be_disabled()
            p.locator('#code').fill('000000')
            click(p, '完成注册')
            expect(p.get_by_role('alert')).to_contain_text('验证码错误')
            p.locator('#code').fill(sms)
        else:
            expect(p.locator('.sms-send')).to_have_count(0)
        if role == 'DOCTOR':
            snap(p, 'doctor')
        click(p, '完成注册' if patient else '提交员工申请')
        expect(p.get_by_role('status')).to_contain_text('注册成功' if patient else '申请已提交')
        expect(p.locator('#password')).to_have_value('')

    try:
        patient = page()
        assert patient.locator('.hospital').evaluate('(el) => el.complete && el.naturalWidth > 0')
        assert patient.locator('.hospital').bounding_box()['x'] < patient.locator('#username').bounding_box()['x']
        expect(patient.locator('#password')).to_have_value('')
        snap(patient, 'login')
        patient.set_viewport_size({'width': 390, 'height': 844})
        snap(patient, 'mobile')
        patient.set_viewport_size({'width': 1440, 'height': 880})
        click(patient, '注册账号')
        expect(patient.locator('.sms-send')).to_be_visible()
        snap(patient, 'patient')
        patient.set_viewport_size({'width': 390, 'height': 844})
        snap(patient, 'patient-mobile')
        click(patient, '返回登录')
        phone = '13800000501'
        signup(patient, phone, 'PATIENT', '演示患者')
        login(patient, phone)
        expect(patient.get_by_title('当前用户')).to_contain_text('演示患者')
        assert int(patient.evaluate("sessionStorage.getItem('his.patientId')")) > 3
        print('患者注册短信和档案绑定通过', flush=True)
        patient.set_viewport_size({'width': 1440, 'height': 880})
        click(patient, '挂号与排班')
        choices = patient.locator('.dept-choices button')
        expect(choices).to_have_count(16)
        expect(patient.locator('.dept-services li')).to_have_count(11)
        expect(patient.locator('.dept-services')).to_contain_text('内镜中心')
        expect(patient.locator('.dept-services')).to_contain_text('专科检查室')
        expect(patient.locator('.dept-services button')).to_have_count(0)
        choices.filter(has_text='心血管内科').click()
        expect(patient.get_by_label('门诊科室筛选')).to_have_value('2')
        expect(patient.locator('article').filter(has_text='心血管内科').first).to_be_visible()
        snap(patient, 'departments')
        patient.set_viewport_size({'width': 390, 'height': 844})
        snap(patient, 'departments-mobile')
        print('门诊排班筛选与服务队列分区通过', flush=True)
        staff = page()
        members = [('DOCTOR', '医生', '1'), ('CASHIER', '收费员', '8'), ('PHARMACIST', '药师', '7')]
        for role, title, unit in members:
            account = '1380000051' + unit
            signup(staff, account, role, '演示' + title)
            login(staff, account)
            expect(staff.get_by_role('alert')).to_contain_text('待审核')
        admin = page()
        click(admin, '管理员')
        click(admin, '登录系统')
        click(admin, '系统管理')
        for role, title, unit in members:
            account = '1380000051' + unit
            row = admin.get_by_role('row').filter(has_text=account)
            click(row, '审核申请')
            admin.locator('dialog[open] select').select_option(unit)
            if role == 'DOCTOR':
                snap(admin, 'approval')
            click(admin, '审核通过')
            expect(row).to_contain_text('已启用')
            login(staff, account)
            expect(staff.get_by_title('当前用户')).to_contain_text('演示' + title)
            staff.get_by_title('当前用户').click()
            click(staff, '退出登录')
            print(title, '待审核、审批、登录通过', flush=True)
        click(admin.get_by_role('row').filter(has_text=phone), '发放重置码')
        click(admin, '已核验身份，生成重置码')
        code = admin.locator('output').inner_text()
        click(admin, '关闭')
        click(staff, '忘记密码？')
        click(staff, '管理员重置码')
        staff.locator('#username').fill(phone)
        snap(staff, 'reset')
        staff.locator('#code').fill(code)
        staff.locator('#password').fill('Updated9')
        staff.locator('#confirm').fill('Updated9')
        click(staff, '确认重置密码')
        expect(staff.get_by_role('status')).to_contain_text('密码已重置')
        patient.reload()
        expect(patient.locator('#username')).to_be_visible()
        login(staff, phone)
        expect(staff.get_by_role('alert')).to_contain_text('账号或密码错误')
        login(staff, phone, 'Updated9')
        expect(staff.get_by_title('当前用户')).to_contain_text('演示患者')
        print('密码重置、新密码登录、旧密码及旧令牌失效通过', flush=True)
        recovery = page()
        recovery.set_viewport_size({'width': 390, 'height': 844})
        click(recovery, '忘记密码？')
        recovery.locator('#username').fill(phone)
        click(recovery, '获取验证码')
        sms = recovery.locator('.sms-message strong').inner_text()
        assert len(sms) == 6 and sms.isdigit()
        expect(recovery.locator('.sms-send')).to_be_disabled()
        # 截图只保留空表单，不保存仍有效的验证码。
        recovery.locator('#code').fill(sms)
        recovery.locator('#password').fill('NewPhone8')
        recovery.locator('#confirm').fill('NewPhone8')
        click(recovery, '确认重置密码')
        expect(recovery.get_by_role('status')).to_contain_text('密码已重置')
        staff.reload()
        expect(staff.locator('#username')).to_be_visible()
        login(recovery, phone, 'Updated9')
        expect(recovery.get_by_role('alert')).to_contain_text('账号或密码错误')
        login(recovery, phone, 'NewPhone8')
        expect(recovery.get_by_title('当前用户')).to_contain_text('演示患者')
        click(staff, '忘记密码？')
        expect(staff.locator('.sms-send')).to_be_visible()
        snap(staff, 'sms')
        staff.set_viewport_size({'width': 390, 'height': 844})
        snap(staff, 'sms-mobile')
        print('患者模拟短信、重发倒计时、密码修改和旧会话失效通过', flush=True)
        assert not errors, errors
    finally:
        browser.close()
