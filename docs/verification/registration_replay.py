"""在专用演示库验证排班请求乱序、患者切换与退号。会产生一条已取消挂号。"""
import sys
from playwright.sync_api import expect, sync_playwright
from production_smoke import button, menu

if sys.argv[1:] != ["--test-h2"]:
    raise SystemExit("请确认本机 15783 为隔离的 H2 test 实例，再加 --test-h2")

with sync_playwright() as w:
    browser = w.chromium.launch(channel="msedge", headless=True)
    page = browser.new_page(viewport={"width": 1440, "height": 900})
    page.set_default_timeout(7000)
    page.goto("http://127.0.0.1:15783/", wait_until="networkidle")
    button(page, "收费员").click()
    button(page, "登录系统").click()
    expect(page).to_have_url("http://127.0.0.1:15783/billing")
    menu(page, "挂号与排班")
    expect(page.get_by_text("请按姓名、就诊卡号或手机号精确检索", exact=False)).to_be_visible()
    expect(page.get_by_role("button", name="周嘉禾")).to_have_count(0)
    dept = page.get_by_label("门诊科室筛选")
    slots = page.locator("main article")
    expect(slots.first).to_be_visible()
    # 留住第一次筛选，先返回第二次的数据。
    delayed = []
    page.route("**/schedules?*deptId=1", lambda r: delayed.append(r), times=1)
    with page.expect_request("**/schedules?*deptId=1"):
        dept.select_option("1")
    expect(slots).to_have_count(0)
    dept.select_option("2")
    expect(slots.first).to_contain_text("心血管内科")
    with page.expect_response("**/schedules?*deptId=1"):
        delayed[0].continue_()
    page.wait_for_load_state("networkidle")
    expect(slots.first).to_contain_text("心血管内科")
    page.route("**/schedules?*", lambda r: r.fulfill(status=500, json={"code": 500, "message": "排班查询失败"}), times=1)
    dept.select_option("1")
    expect(page.get_by_role("alert")).to_contain_text("排班查询失败")
    expect(slots).to_have_count(0)
    page.get_by_label("出诊日期").clear()
    expect(page.get_by_role("alert")).to_contain_text("请选择出诊日期")
    button(page, "重置筛选").click()
    expect(slots.first).to_contain_text("呼吸内科")
    print("排班乱序、故障、日期清空和恢复通过", flush=True)

    def choose(name):
        page.get_by_label("检索患者档案").fill(name)
        button(page, "检索").click()
        page.get_by_role("button", name=name).first.click()
        expect(page.locator("main")).to_contain_text("已选定：" + name)

    choose("周嘉禾")
    expect(button(slots.filter(has_text="上午").first, "同时段已挂号")).to_be_disabled()
    expect(page.locator("main")).to_contain_text("今日已有有效挂号")
    page.screenshot(path=".tools.local/feedback-cashier.png",full_page=True)
    # 选下午，避免与门诊回放已使用的上午号冲突。
    page.once("dialog", lambda dialog: dialog.accept())
    button(slots.filter(has_text="下午").first, "立即挂号").click()
    expect(page.locator("main")).to_contain_text("取号成功")
    button(page, "退号").click()
    expect(button(page, "确定退号")).to_be_visible()
    choose("赵测试")
    expect(button(page, "确定退号")).to_have_count(0)
    expect(button(page, "退号")).to_have_count(0)
    expect(page.locator("main")).not_to_contain_text("取号成功")
    page.get_by_label("检索患者档案").fill("周嘉禾")
    expect(button(page, "立即挂号").first).to_be_disabled()
    choose("周嘉禾")
    button(page, "退号").click()
    button(page, "确定退号").click()
    expect(page.locator("main")).to_contain_text("已退号")
    print("代挂、换人隔离、重新检索与退号通过", flush=True)

    page.get_by_title("当前用户").click()
    button(page, "退出登录").click()
    button(page, "管理员").click()
    button(page, "登录系统").click()
    # 模拟医生位于第二页，其余数据仍由实际后端加载。
    def users(route):
        page2 = "page=2&" in route.request.url
        records = [{"id": 999, "realName": "分页医生", "enabled": True, "deptId": 1, "role": "DOCTOR"}] if page2 else [
            {"id": i, "role": "PATIENT"} for i in range(1, 101)]
        route.fulfill(json={"code": 200, "data": {"records": records, "total": 101}})
    page.route("**/admin/users?*", users)
    menu(page, "挂号与排班")
    page.get_by_text("手动加班与额外号源").click()
    doctor = page.get_by_label("新增排班医生")
    doctor.select_option("999")
    page.get_by_label("新增排班科室").select_option("2")
    expect(doctor).to_have_value("")
    expect(button(page, "创建排班与号源池")).to_be_disabled()
    print("分页医生与科室联动通过")
    menu(page, "检查调度")
    queue = page.get_by_label("检验科排队人数")
    expect(queue).to_have_value("6")
    queue.fill("9")
    page.once("dialog", lambda dialog: dialog.accept())
    button(page, "写入检验科实际队列").click()
    expect(page.locator("main")).to_contain_text("检验科实际队列已更新")
    expect(page.locator("main")).to_contain_text("实际队列 9 人")
    menu(page, "运营指挥台")
    button(page, "重置早高峰").click()
    with page.expect_response("**/demo/reset-rush-hour") as reset:
        button(page, "确认恢复演示场景").click()
    assert reset.value.ok and reset.value.json()["code"] == 200
    expect(page.locator(".ana-notice")).to_be_visible()
    menu(page, "检查调度")
    expect(queue).to_have_value("6")
    print("演示库修改实际队列、恢复早高峰与重新查询通过")
    browser.close()
