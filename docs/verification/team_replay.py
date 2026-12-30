"""仅用于本机 15793 独立空 team 测试库，会写入虚构账号、药品和就诊记录。"""
import os
import sys
from pathlib import Path
from playwright.sync_api import expect, sync_playwright
from production_smoke import button, menu

if sys.argv[1:] != ["--fresh-team"] or not os.environ.get("AUDIT_TEST_PASSWORD"):
    raise SystemExit("请准备独立空库并设置 AUDIT_TEST_PASSWORD，再加 --fresh-team")
host = "http://127.0.0.1:15793/"
out = Path(".tools.local/five-team/screens")
out.mkdir(parents=True, exist_ok=True)
password = "Practice8"
members = [
    ("PATIENT", "患者", "13900000200", None),
    ("DOCTOR", "医生", "13900000201", "1"),
    ("CASHIER", "收费员", "13900000202", "8"),
    ("PHARMACIST", "药师", "13900000203", "7"),
]


def click(page, name):
    button(page, name).first.click()


def login(page, name, pw):
    page.locator("#username").fill(name)
    page.locator("#password").fill(pw)
    click(page, "登录系统")
    page.locator(".o3").wait_for()


def pay(page):
    if button(page, "去缴费（缴费后进入医生队列）→").count():
        expect(button(page, "去缴费（缴费后进入医生队列）→")).to_have_count(2)
        button(page, "去缴费（缴费后进入医生队列）→").first.click()
        expect(page.get_by_role("heading", name="我的缴费", exact=True)).to_be_visible()
    else:
        expect(page).to_have_url(host + "billing")
        click(page, "刷新账单")
    with page.expect_response(lambda r: r.url.endswith("/pay") and r.ok):
        click(page, "缴费")
    expect(page.locator("main")).to_contain_text("已缴费")


with sync_playwright() as w:
    browser = w.chromium.launch(channel="msedge", headless=True)
    errors = []

    def open_page():
        page = browser.new_page(viewport={"width": 1440, "height": 920})
        page.set_default_timeout(7500)
        page.on("dialog", lambda d: d.accept())
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.on("response", lambda r: errors.append((r.url, r.status)) if r.status >= 400 else None)
        page.goto(host, wait_until="networkidle")
        expect(button(page, "管理员")).to_have_count(0)
        return page

    admin = open_page()
    login(admin, "admin", os.environ["AUDIT_TEST_PASSWORD"])
    expect(admin.locator(".ana-chart-congestion svg")).to_be_visible()
    expect(button(admin, "重置早高峰")).to_have_count(0)
    menu(admin, "系统管理")
    expect(admin.locator("main")).to_contain_text("共 1 个账号")
    clinic = "联测儿科门诊"
    click(admin, "新增门诊")
    admin.get_by_label("门诊名称").fill(clinic)
    admin.get_by_label("楼栋").fill("二号楼")
    admin.get_by_label("楼层").fill("3")
    admin.get_by_label("分区（1–10）").fill("2")
    admin.get_by_label("平均接诊时长（分钟）").fill("12")
    admin.screenshot(path=out / "new-clinic.png")
    click(admin, "创建门诊")
    expect(admin.get_by_role("status")).to_contain_text(clinic)
    click(admin, "门诊管理")
    clinic_row = admin.get_by_role("row").filter(has_text=clinic)
    click(clinic_row, "编辑")
    admin.get_by_label("楼栋").fill("三号楼")
    click(admin, "保存修改")
    expect(clinic_row).to_contain_text("三号楼")
    click(clinic_row, "停用")
    expect(clinic_row).to_contain_text("已停用")
    click(clinic_row, "启用")
    expect(clinic_row).to_contain_text("开放")
    print("管理员新增、编辑、停用及启用门诊通过")
    menu(admin, "处方审方")
    expect(admin.locator("main")).to_contain_text("暂无患者")
    expect(admin.locator("main")).to_contain_text("暂无药品")
    expect(button(admin, "过敏阻断")).to_have_count(0)
    expect(button(admin, "开始预检")).to_be_disabled()
    admin.screenshot(path=out / "empty.png")
    print("空库无演示场景、预检禁止提交通过")
    pages = []
    for role, label, phone, unit in members:
        p = open_page()
        pages.append(p)
        click(p, "注册账号")
        p.locator("#role").select_option(role)
        p.locator("#realName").fill("联测" + label)
        p.locator("#username").fill(phone)
        p.locator("#password").fill(password)
        p.locator("#confirm").fill(password)
        if unit:
            click(p, "提交员工申请")
            expect(p.get_by_role("status")).to_contain_text("申请已提交")
            menu(admin, "系统管理")
            click(admin, "刷新列表")
            row = admin.get_by_role("row").filter(has_text=phone)
            click(row, "审核申请")
            choice = admin.locator("dialog[open] select")
            if role == "DOCTOR":
                choice.select_option(label=clinic)
            else:
                expect(choice).not_to_contain_text(clinic)
                choice.select_option(unit)
            click(admin, "审核通过")
            expect(row).to_contain_text("已启用")
        else:
            click(p, "获取验证码")
            p.locator("#code").fill(p.locator(".sms-message strong").inner_text())
            click(p, "完成注册")
            expect(p.get_by_role("status")).to_contain_text("注册成功")
        login(p, phone, password)
        expect(p.get_by_title("当前用户")).to_contain_text("联测" + label)
        print(label, "新账号登录通过")

    patient, doctor, cashier, pharmacist = pages
    menu(admin, "系统管理")
    click(admin, "门诊管理")
    row = admin.get_by_role("row").filter(has_text=clinic)
    expect(row).to_contain_text("联测医生")
    expect(row).to_contain_text("15 / 15")
    with admin.expect_response(lambda r: "/schedules?date=" in r.url and r.ok):
        click(admin, "立即补排 7 天")
    expect(admin.get_by_role("status")).to_contain_text("无需补班")
    expect(row).to_contain_text("15 / 15")
    admin.screenshot(path=out / "auto-roster.png", full_page=True)
    click(patient, "刷新号源")
    expect(patient.locator(".dept-choices button").filter(has_text="眼科")).to_contain_text("暂无号源")
    expect(patient.locator("article").first).to_contain_text("联测医生")
    expect(patient.locator("article").first).to_contain_text(clinic)
    click(patient, "立即挂号")
    expect(patient.locator("main")).to_contain_text("取号成功")
    expect(button(patient, "同时段已挂号")).to_be_disabled()
    expect(patient.locator("article").first).to_contain_text("未打卡")
    patient.evaluate("window.scrollTo(0, 0)")
    patient.screenshot(path=out / "booked.png", full_page=True)
    pay(patient)
    print("医生审核自动排班、患者挂号和自助缴费通过")
    menu(pharmacist, "西药房发药")
    pharmacist.get_by_text("新增药品", exact=True).click()
    form = pharmacist.locator("details form")
    drug = {"drugCode": "UI001", "name": "联测样品", "category": "教学", "spec": "模拟包装",
            "unit": "盒", "stockQty": "10", "safetyStock": "2", "maxSingleDose": "3", "price": "5"}
    for name, value in drug.items():
        form.locator(f'[name="{name}"]').fill(value)
    click(pharmacist, "保存药品")
    expect(pharmacist.locator("main")).to_contain_text("药品已新增")
    pharmacist.get_by_label("联测样品补货数量").fill("2")
    click(pharmacist, "补货")
    row = pharmacist.get_by_role("row").filter(has_text="联测样品")
    expect(row).to_contain_text("12 盒")
    print("药师建药与补货通过")

    menu(admin, "处方审方")
    admin.get_by_label("选择患者").select_option(index=1)
    click(admin, "添加药品")
    click(admin, "开始预检")
    expect(admin.locator(".outcome.PASS")).to_be_visible()
    expect(button(admin, "过敏阻断")).to_have_count(0)
    admin.screenshot(path=out / "manual.png")
    doctor.get_by_title("当前用户").click()
    click(doctor, "暂停接诊")
    expect(doctor.locator("dialog[open]")).to_have_count(0)
    menu(patient, "挂号与排班")
    expect(patient.locator("article").first).to_contain_text("暂停接诊")

    # 仅模拟本次摘要无余号，其他打卡、实时排班和队列请求均走实际接口。
    def exhausted(route):
        response = route.fetch()
        body = response.json()
        body["data"]["remainQuota"] = 0
        route.fulfill(response=response, json=body)

    doctor.route("**/doctor/summary", exhausted)
    doctor.get_by_title("当前用户").click()
    with doctor.expect_event("dialog") as warning:
        click(doctor, "上班打卡")
    assert warning.value.message == "您今日暂无排班号源，患者暂时无法挂号，请联系管理员放号"
    doctor.unroute("**/doctor/summary", exhausted)
    click(patient, "刷新号源")
    expect(patient.locator("article").first).to_contain_text("在岗接诊")
    expect(doctor.get_by_title("当前用户")).to_contain_text("在岗")
    expect(doctor.locator("dialog[open]")).to_have_count(0)
    with doctor.expect_response("**/doctor/queue", timeout=15000):
        doctor.wait_for_load_state("networkidle")
    expect(button(doctor, "叫号")).to_be_visible()
    click(doctor, "刷新队列")
    click(doctor, "叫号")
    expect(button(doctor, "完成接诊")).to_be_visible()
    rail = doctor.locator(".toolrail")
    rail.get_by_title("前置审方预检").click()
    expect(button(doctor, "添加药品")).to_be_enabled()
    expect(button(doctor, "过敏阻断")).to_have_count(0)
    rail.get_by_title("问诊病历").click()
    for field in doctor.locator(".drawer:visible textarea").all():
        field.fill("虚构课程练习")
    click(doctor, "保存病历")
    expect(doctor.locator(".drawer:visible")).to_contain_text("病历已保存")
    rail.get_by_title("医嘱篮").click()
    click(doctor, "添加药品")
    doctor.get_by_placeholder("请填写用法用量").fill("仅供课程测试")
    click(doctor, "提交处方")
    expect(doctor.locator(".drawer:visible")).to_contain_text("处方已开具")
    click(doctor, "完成接诊")
    expect(doctor.locator("main")).to_contain_text("候诊总表")
    print("医生上班、接诊、病历、处方和完诊通过")
    pay(cashier)
    click(pharmacist, "刷新药房")
    click(pharmacist, "确认发药")
    expect(row).to_contain_text("11 盒")
    pharmacist.screenshot(path=out / "dispensed.png")
    menu(patient, "我的档案")
    click(patient, "查看本人全景")
    menu(patient, "电子病历")
    expect(patient.locator("main")).to_contain_text("虚构课程练习")
    patient.screenshot(path=out / "archive.png")
    print("收费员收款、药师发药扣库存、患者查询归档病历通过")
    applicant = open_page()
    click(applicant, "注册账号")
    applicant.locator("#role").select_option("CASHIER")
    applicant.locator("#realName").fill("待驳回申请")
    applicant.locator("#username").fill("13900000204")
    for field in ("#password", "#confirm"):
        applicant.locator(field).fill(password)
    click(applicant, "提交员工申请")
    expect(applicant.get_by_role("status")).to_contain_text("申请已提交")
    menu(admin, "系统管理")
    pending = admin.get_by_role("row").filter(has_text="13900000204")
    click(pending, "审核申请")
    click(admin, "驳回申请")
    expect(pending).to_have_count(0)
    expect(admin.locator("main")).to_contain_text("共 5 个账号")
    assert not errors, errors
    print("驳回单独的测试申请，原有五个账号保留")
    expect(button(admin.get_by_role("row").filter(has_text="admin"), "删除账号")).to_have_count(0)
    # 只在这次新建的隔离库内创建和删除一次性账号。
    phone = "13900000205"
    extra = open_page()
    click(extra, "注册账号")
    extra.locator("#role").select_option("CASHIER")
    extra.locator("#realName").fill("临时删除测试")
    extra.locator("#username").fill(phone)
    for field in ("#password", "#confirm"):
        extra.locator(field).fill(password)
    click(extra, "提交员工申请")
    expect(extra.get_by_role("status")).to_contain_text("申请已提交")
    click(admin, "刷新列表")
    target = admin.get_by_role("row").filter(has_text=phone)
    expect(target).to_have_count(1)
    expect(button(target, "删除账号")).to_have_count(0)
    click(target, "审核申请")
    admin.locator("dialog[open] select").select_option("8")
    click(admin, "审核通过")
    click(target, "删除账号")
    confirm = admin.get_by_label("请输入上方账号以确认删除")
    confirm.fill(phone[:-1])
    expect(button(admin, "确认删除")).to_be_disabled()
    click(admin, "取消")
    expect(target).to_have_count(1)
    click(target, "删除账号")
    expect(confirm).to_have_value("")
    confirm.fill(phone)
    admin.screenshot(path=out / "delete-confirm.png")
    click(admin, "确认删除")
    expect(admin.get_by_role("status")).to_contain_text("账号已删除")
    expect(target).to_have_count(0)
    expect(admin.locator("main")).to_contain_text("共 5 个账号")
    assert not errors, errors
    print("删除权限、账号确认、取消、删除后列表及总数通过")
    phone = "13900000206"
    temp = open_page()
    click(temp, "注册账号")
    temp.locator("#role").select_option("PATIENT")
    temp.locator("#realName").fill("临时患者")
    temp.locator("#username").fill(phone)
    for field in ("#password", "#confirm"):
        temp.locator(field).fill(password)
    click(temp, "获取验证码")
    temp.locator("#code").fill(temp.locator(".sms-message strong").inner_text())
    click(temp, "完成注册")
    expect(temp.get_by_role("status")).to_contain_text("注册成功")
    menu(admin, "患者名录")
    directory = admin.locator(".pf-list")
    expect(directory).to_contain_text(phone)
    menu(doctor, "患者名录")
    doctor.get_by_label("按姓名、就诊卡号或手机号检索").fill(phone)
    click(doctor, "检索")
    expect(doctor.locator(".pf-list")).to_contain_text("无接诊关系，仅供核对")
    expect(doctor.locator(".pf-list")).not_to_contain_text(phone)
    expect(button(doctor, "患者全景")).to_have_count(0)
    menu(doctor, "处方审方")
    selection = doctor.get_by_label("选择患者")
    expect(selection).to_contain_text("联测患者")
    expect(selection).not_to_contain_text("临时患者")
    # 已打开的管理员审方页应在账号删除后清空原选择。
    audit = open_page()
    login(audit, "admin", os.environ["AUDIT_TEST_PASSWORD"])
    menu(audit, "处方审方")
    selected = audit.get_by_label("选择患者")
    expect(selected).to_contain_text("临时患者")
    selected.select_option(index=2)
    menu(admin, "系统管理")
    click(admin.get_by_role("row").filter(has_text=phone), "删除账号")
    confirm.fill(phone)
    click(admin, "确认删除")
    expect(admin.get_by_role("status")).to_contain_text("账号已删除")
    menu(admin, "患者名录")
    expect(directory).to_contain_text("联测患者")
    expect(directory).not_to_contain_text(phone)
    admin.get_by_label("按姓名、就诊卡号或手机号检索").fill(phone)
    click(admin, "检索")
    expect(directory).to_contain_text("暂无匹配的患者档案")
    doctor.evaluate("window.dispatchEvent(new Event('focus'))")
    expect(selection).not_to_contain_text("临时患者")
    audit.evaluate("window.dispatchEvent(new Event('focus'))")
    expect(selected).not_to_contain_text("临时患者")
    expect(selected).to_have_value("0")
    menu(admin, "处方审方")
    patients = admin.get_by_label("选择患者")
    expect(patients).to_contain_text("联测患者")
    expect(patients).not_to_contain_text("临时患者")
    print("处方审方下拉框和已打开的医生页面均排除已删患者")
    assert not errors, errors
    print("患者账号删除后名录和手机号检索均不再显示，正常患者保留")
    recovery = open_page()
    click(recovery, "忘记密码？")
    recovery.locator("#username").fill(members[1][2])
    click(recovery, "获取验证码")
    recovery.locator("#code").fill(recovery.locator(".sms-message strong").inner_text())
    new_password = os.urandom(16).hex()
    for field in ("#password", "#confirm"):
        recovery.locator(field).fill(new_password)
    click(recovery, "确认重置密码")
    expect(recovery.get_by_role("status")).to_contain_text("密码已重置")
    login(recovery, members[1][2], new_password)
    assert not errors, errors
    print("已审核医生模拟短信重置和新密码登录通过")
    browser.close()
