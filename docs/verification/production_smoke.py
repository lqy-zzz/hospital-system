"""在本机 Vite preview 生产包上核对五角色菜单、全景、图表与会话。只使用演示库。"""

import argparse
from pathlib import Path
from playwright.sync_api import expect, sync_playwright


ROUTE_CHART = '[aria-label="传统顺序 157 分钟，智能调度 117 分钟"] svg'
MENUS = {
    "患者": {"我的就诊","检查调度", "我的档案", "挂号与排班", "我的缴费"},
    "医生": {"检查调度", "处方审方", "患者名录", "门诊服务队列", "运营指挥台"},
    "收费员": {"检查调度", "患者名录", "挂号与排班", "收费结算"},
    "药师": {"检查调度", "处方审方", "西药房发药"},
    "管理员": {"检查调度", "处方审方", "患者名录", "挂号与排班", "收费结算", "西药房发药", "运营指挥台", "系统管理"},
}
SECTIONS = ["患者概览", "生命体征", "过敏与风险", "电子病历", "处方与医嘱", "检查与导诊路线", "收费账单", "就诊时间轴"]


def button(page, label):
    return page.get_by_role("button", name=label, exact=True)


def menu(page, label):
    button(page.locator("nav"), label).click()


def account(page, role, logout=False):
    page.get_by_title("当前用户").click()
    expect(page.locator("dialog[open] h2")).to_contain_text(role)
    button(page.locator("dialog[open]"), "退出登录" if logout else "关闭").click()


def exercise(page, title, role):
    main = page.locator("main")
    if title == "挂号与排班":
        with page.expect_response("**/schedules?*deptId=2"):
            page.get_by_label("门诊科室筛选").select_option("2")
        expect(main.locator("article").first).to_contain_text("心血管内科")
        button(page, "重置筛选").click()
        expect(main.locator("article").first).to_contain_text("呼吸内科")
        expect(page.get_by_label("新增排班医生")).to_have_count(int(role == "管理员"))
    elif title == "我的档案":
        button(page, "重新核对绑定").click()
        expect(main).to_contain_text("P20261227001")
    elif title == "患者名录":
        main.get_by_placeholder("姓名 / 就诊卡号 / 手机号").fill("赵测试")
        with page.expect_response("**/patients?*"):
            button(main, "检索").click()
        expect(main).to_contain_text("P20261227001")
        expect(button(main, "患者全景")).to_have_count(int(role != "收费员"))
        if role == "收费员":
            expect(main).not_to_contain_text("历史就诊归档")
    elif title == "门诊服务队列":
        expect(page.get_by_label("切换院区与诊室")).to_have_count(0)
        expect(page.get_by_label("本人所属科室")).to_contain_text("呼吸内科")
        page.bring_to_front()
        refresh = button(page, "刷新队列")
        with page.expect_response("**/doctor/queue"):
            refresh.click()
        expect(refresh).to_be_enabled()
        for event in ("focus", "visibilitychange"):
            with page.expect_response("**/doctor/queue"):
                page.evaluate("e => (e === 'focus' ? window : document).dispatchEvent(new Event(e))", event)
            # 静默刷新包括五个并行请求，等本轮全部结束再模拟下一次切回。
            page.wait_for_load_state("networkidle")
            page.wait_for_timeout(550)
        roster = main.get_by_text("我的排班 · 未来 7 天")
        roster.click()
        expect(main.locator("details[open] table")).to_contain_text("呼吸内科")
        roster.click()
        page.get_by_label("筛选优先级").select_option(label="紧急")
        page.get_by_label("筛选优先级").select_option("")
        main.get_by_placeholder("搜索患者姓名").fill("不存在的患者")
        expect(button(main, "叫号")).to_have_count(0)
        main.get_by_placeholder("搜索患者姓名").clear()
        expect(main).to_contain_text("候诊总表")
    elif title == "检查调度" and role == "患者":
        expect(main).to_contain_text("我的检查路线")
        expect(main).not_to_contain_text("模拟排队")
        expect(main.locator('input[type="range"]')).to_have_count(0)
        with page.expect_response("**/scheduling/my-route") as result:
            button(main,"刷新路线").click()
        assert result.value.ok
        plan = result.value.json()["data"]["plan"]
        if plan:
            label = f"传统顺序 {plan['naiveMinutes']} 分钟，智能调度 {plan['optimizedMinutes']} 分钟"
            expect(main.get_by_role("img", name=label).locator("svg")).to_be_visible()
            assert all(s["queueAhead"] == 0 for s in plan["steps"])
            assert plan["optimizedMinutes"] != 117
        else:
            expect(main).to_contain_text("暂无待检查项目")
    elif title == "检查调度":
        expect(page.locator(ROUTE_CHART)).to_be_visible()
        button(main, "传统顺序").click()
        expect(button(main, "传统顺序")).to_have_attribute("aria-pressed", "true")
        button(main, "智能调度").click()
        with page.expect_response("**/scheduling/optimize"):
            button(main, "重新计算").click()
        expect(page.locator(ROUTE_CHART)).to_be_visible()
    elif title == "我的就诊":
        expect(main).to_contain_text("每 10 秒自动更新")
        button(main,"刷新").click()
    elif title == "处方审方" and role == "药师":
        expect(main).to_contain_text("待审处方")
        expect(main).not_to_contain_text("患者档案编号")
    elif title == "处方审方":
        for case, result in [("配伍禁忌", "BLOCK"), ("重复用药", "WARN"), ("超量预警", "WARN"),
                             ("正常放行", "PASS"), ("过敏阻断", "BLOCK")]:
            button(main, case).click()
            with page.expect_response("**/audit/prescription"):
                button(main, "开始预检").click()
            expect(main.locator(".outcome." + result)).to_be_visible()
    elif title in ("收费结算","我的缴费"):
        button(main, "刷新账单").click()
        main.locator("select").select_option("MOCK_WECHAT")
        expect(main.locator("select")).to_have_value("MOCK_WECHAT")
        expect(main).to_contain_text("待缴金额")
        if role == "患者":
            expect(main).not_to_contain_text("今日实收")
    elif title == "西药房发药":
        button(main, "刷新药房").click()
        main.get_by_text("新增药品", exact=True).click()
        expect(main.locator('[name="drugCode"]')).to_be_visible()
        main.get_by_label("阿莫西林胶囊补货数量").fill("1")
        expect(main.get_by_label("阿莫西林胶囊补货数量")).to_have_value("1")
    elif title == "运营指挥台":
        button(main, "刷新").click()
        expect(main.locator(".ana-chart-congestion svg")).to_be_visible()
        expect(main.locator(".ana-chart-revenue svg")).to_have_count(int(role == "管理员"))
        expect(button(main, "重置早高峰")).to_have_count(int(role == "管理员"))
    elif title == "系统管理":
        button(main, "刷新列表").click()
        expect(main).to_contain_text("dr_zhang")
        button(main, "发放重置码").first.click()
        expect(page.locator("dialog[open]")).to_contain_text("已核验身份")
        button(page.locator("dialog[open]"), "取消").click()
    else:
        raise AssertionError(title)


def check_role(page, role, port, output):
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.on("response", lambda r: errors.append((r.status, r.url)) if r.status >= 400 else None)
    page.set_default_timeout(8500)
    page.goto(f"http://127.0.0.1:{port}/", wait_until="networkidle")
    expect(page.locator('script[type=module][src^="/assets/"]')).to_have_count(1)
    button(page, role).click()
    with page.expect_response("**/api/v1/auth/login") as login:
        button(page, "登录系统").click()
    user = login.value.json()["data"]["user"]
    account(page, role)
    with page.expect_response("**/api/v1/auth/me") as refresh:
        page.reload(wait_until="networkidle")
    assert refresh.value.json()["data"] == user and user["patientId"] == (1 if role == "患者" else None)
    nav = page.locator("nav")
    expect(nav.locator("button")).to_have_count(len(MENUS[role]))
    labels = nav.locator("button").all_inner_texts()
    assert set(labels) == MENUS[role], labels

    def snap(name):
        if output:
            page.screenshot(path=output / f"{user['role']}-{name}.png", full_page=True)

    for title in labels:
        print(role, title, flush=True)
        menu(page, title)
        exercise(page, title, role)
        expect(page.locator("main [role=alert]")).to_have_count(0)
        snap(page.url.split("/")[-1])
        if title == "我的档案" or (title == "患者名录" and role != "收费员"):
            button(page, "查看本人全景" if role == "患者" else "患者全景").click()
            for section in SECTIONS:
                menu(page, section)
                expect(page.locator("main h1")).to_have_text(section)
                expect(page.locator("main [role=alert]")).to_have_count(0)
            snap("timeline")
            menu(page, "返回服务队列" if role == "医生" else "返回患者档案")

    if role in ("管理员", "医生", "收费员"):
        page.get_by_title("快速建档").click()
        expect(button(page, "保存档案")).to_be_visible()
        page.reload(wait_until="networkidle")
        expect(button(page, "保存档案")).to_be_visible()
        button(page, "取消").click()
        expect(button(page, "开窗建档")).to_be_visible()
        page.get_by_title("快速建档").click()
        expect(button(page, "保存档案")).to_be_visible()
        button(page, "取消").click()
    if role in ("患者", "药师", "收费员"):
        forbidden = 2 if role == "患者" else 1
        page.goto(f"http://127.0.0.1:{port}/patients/{forbidden}/chart", wait_until="networkidle")
        expect(page.get_by_role("alert")).to_have_text("无权查看此档案")
        expect(page.locator(".chart-content")).to_have_count(0)
    page.get_by_title("切换应用").click()
    button(page.locator("dialog[open]"), labels[0]).click()
    expect(page.locator("dialog[open]")).to_have_count(0)
    page.set_viewport_size({"width": 390, "height": 844})
    button(page, "导航").click()
    menu(page, "检查调度")
    if role == "患者":
        expect(page.locator("main")).to_contain_text("我的检查路线")
    else:
        expect(page.locator(ROUTE_CHART)).to_be_visible()
    assert page.evaluate("document.documentElement.scrollWidth <= innerWidth")
    snap("mobile")
    account(page, role, logout=True)
    expect(button(page, "登录系统")).to_be_visible()
    assert not page.evaluate("sessionStorage.getItem('his.token') || sessionStorage.getItem('his.patientId')")
    assert not errors, errors
    print(role, "通过", flush=True)


def check_load_failure(page, port):
    """模拟部署时旧图表文件失效，验证当前页报错不会让整个工作台白屏。"""
    page.set_default_timeout(12000)
    # 预加载失败后浏览器还会再次发起动态导入，须覆盖两次请求。
    chart_asset = "**/assets/echarts-*.js"
    page.route(chart_asset, lambda route: route.abort())
    page.goto(f"http://127.0.0.1:{port}/", wait_until="networkidle")
    page.get_by_role("button", name="医生", exact=True).click()
    page.get_by_role("button", name="登录系统").click()
    menu(page, "检查调度")
    expect(page.get_by_role("alert")).to_contain_text("当前页面加载失败")
    nav = page.locator("nav")
    nav.get_by_text("处方审方", exact=True).click()
    expect(page.get_by_role("button", name="开始预检")).to_be_visible()
    nav.get_by_text("检查调度", exact=True).click()
    page.unroute(chart_asset)
    page.get_by_role("button", name="刷新页面").click()
    expect(page.locator(ROUTE_CHART)).to_be_visible(timeout=12000)
    account(page, "医生")
    print("图表分包加载失败、切换与刷新恢复通过")


def check_session_recovery(page, port):
    """注入网络故障与迟到响应。验证的是页面和真实 Axios 拦截器。"""
    page.set_default_timeout(12000)
    page.goto(f"http://127.0.0.1:{port}/", wait_until="networkidle")
    page.evaluate("""() => {
        sessionStorage.setItem('expiredCount', '0')
    }""")
    page.add_init_script("""window.addEventListener('his:expired', () => {
        sessionStorage.expiredCount = String(Number(sessionStorage.expiredCount) + 1)
    })""")

    def button(name):
        return page.get_by_role("button", name=name, exact=True)

    def sign_in(role):
        button(role).click()
        button("登录系统").click()
        account(page, role)

    def token():
        return page.evaluate("sessionStorage.getItem('his.token')")

    def expired():
        return page.evaluate("Number(sessionStorage.expiredCount)")

    sign_in("患者")
    original = token()
    me = "**/api/v1/auth/me"
    for code, message in [(0, "暂时无法验证"), (403, "无权"), (500, "暂时无法验证")]:
        def fail(route):
            if code == 0:
                route.abort()
            else:
                route.fulfill(status=code, json={"code": code, "message": "演示故障"})

        page.route(me, fail, times=1)
        page.reload()
        expect(page.get_by_role("alert")).to_contain_text(message)
        expect(page.locator("nav")).to_have_count(0)
        assert token() == original and expired() == 0
        button("重新验证").click()
        account(page, "患者")

    # 挂起旧账号发出的目录请求。在同一文档内退出并登录另一个账号，再放回旧 401。
    delayed = []
    page.route("**/api/v1/scheduling/my-route", lambda route: delayed.append(route), times=1)
    with page.expect_request("**/api/v1/scheduling/my-route"):
        menu(page, "检查调度")
    account(page, "患者", logout=True)
    sign_in("医生")
    menu(page, "检查调度")
    expect(page.locator(ROUTE_CHART)).to_be_visible()
    latest = token()
    assert latest and latest != original and len(delayed) == 1
    with page.expect_response(lambda r: r.status == 401):
        delayed[0].fulfill(status=401, json={"code": 401, "message": "旧会话"})
    page.wait_for_load_state("networkidle")
    account(page, "医生")
    assert token() == latest and expired() == 0

    page.route(me, lambda r: r.fulfill(status=401, json={"code": 401}), times=1)
    page.reload()
    expect(button("登录系统")).to_be_visible()
    assert token() is None and expired() == 1
    print("断网、403、500 保留会话并重试，迟到 401 不影响新会话，当前 401 退出一次，均通过")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=4173, help="本机 Vite preview 端口")
    parser.add_argument("--screenshots", type=Path, help="保存各角色的页面截图")
    # 保留旧命令行参数，现在默认覆盖所有页面。
    for flag in ("--doctor", "--analytics"):
        parser.add_argument(flag, action="store_true", help=argparse.SUPPRESS)
    args = parser.parse_args()
    if args.screenshots:
        args.screenshots.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="msedge", headless=True)
        try:
            for role in MENUS:
                page = browser.new_page(viewport={"width": 1366, "height": 850})
                try:
                    check_role(page, role, args.port, args.screenshots)
                finally:
                    page.context.close()
            for check in (check_load_failure, check_session_recovery):
                page = browser.new_page(viewport={"width": 1366, "height": 850})
                try:
                    check(page, args.port)
                finally:
                    page.context.close()
        finally:
            browser.close()


if __name__ == "__main__":
    main()
