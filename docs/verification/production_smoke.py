"""在本机 Vite preview 生产包上核对五角色会话、图表与菜单。只使用演示库。"""

import argparse
from playwright.sync_api import expect, sync_playwright


ROUTE_CHART = '[aria-label="传统顺序 157 分钟，智能调度 117 分钟"] svg'
MENUS = {
    "患者": {"检查调度", "患者档案", "挂号大厅", "收费结算"},
    "医生": {"检查调度", "处方审方", "患者档案", "医生工作站", "运营看板"},
    "收费员": {"检查调度", "患者档案", "挂号大厅", "收费结算"},
    "药师": {"检查调度", "处方审方", "药房管理"},
    "管理员": {"检查调度", "处方审方", "患者档案", "挂号大厅", "收费结算", "药房管理", "运营看板"},
}


def check_role(page, role, port, require_pages):
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.set_default_timeout(12000)
    try:
        page.goto(f"http://127.0.0.1:{port}/", wait_until="networkidle")
        expect(page.locator('script[type=module][src^="/assets/"]')).to_have_count(1)
        page.get_by_role("button", name=role, exact=True).click()
        with page.expect_response("**/api/v1/auth/login") as login:
            page.get_by_role("button", name="登录系统").click()
        user = login.value.json()["data"]["user"]
        expect(page.locator(".who small")).to_have_text(role)
        expect(page.locator(ROUTE_CHART)).to_be_visible()
        with page.expect_response("**/api/v1/auth/me") as refresh:
            page.reload(wait_until="networkidle")
        if refresh.value.json()["data"] != user or user["patientId"] != (1 if role == "患者" else None):
            raise AssertionError(f"{role} 刷新后账号或档案不符")
        expect(page.locator(".who small")).to_have_text(role)
        nav = page.locator("aside nav")
        if set(nav.locator("button").all_inner_texts()) != MENUS[role]:
            raise AssertionError(f"{role} 菜单不符")
        route_chart = page.locator(ROUTE_CHART)
        expect(route_chart).to_be_visible()
        if "处方审方" in MENUS[role]:
            nav.get_by_text("处方审方", exact=True).click()
            page.get_by_role("button", name="过敏阻断").click()
            page.get_by_role("button", name="开始预检").click()
            expect(page.locator(".outcome.BLOCK")).to_be_visible()
        for title in sorted(MENUS[role] & require_pages):
            nav.get_by_text(title, exact=True).click()
            if title == "运营看板":
                expect(page.locator(".ana-chart-congestion svg")).to_be_visible()
                revenue_chart = page.locator(".ana-chart-revenue svg")
                if role == "管理员":
                    expect(revenue_chart).to_be_visible()
                else:
                    expect(revenue_chart).to_have_count(0)
                expect(page.get_by_role("button", name="重置早高峰")).to_have_count(int(role == "管理员"))
            elif title == "医生工作站":
                expect(page.get_by_role("group", name="接诊状态")).to_be_visible()
        if "运营看板" in MENUS[role] & require_pages:
            # 复用同一图表分包，确认切换页面后仍能重新挂载调度图。
            nav.get_by_text("检查调度", exact=True).click()
            expect(route_chart).to_be_visible()
        page.get_by_role("button", name="退出登录").click()
        expect(page.get_by_role("button", name="登录系统")).to_be_visible()
        if page.evaluate("sessionStorage.getItem('his.token')"):
            raise AssertionError(f"{role} 退出后会话未清理")
    finally:
        if errors:
            raise AssertionError(f"{role} 页面异常 {errors}")
    print(f"{role} 通过")


def check_load_failure(page, port):
    """模拟部署时旧图表文件失效，验证当前页报错不会让整个工作台白屏。"""
    page.set_default_timeout(12000)
    # 预加载失败后浏览器还会再次发起动态导入，须覆盖两次请求。
    chart_asset = "**/assets/echarts-*.js"
    page.route(chart_asset, lambda route: route.abort())
    page.goto(f"http://127.0.0.1:{port}/", wait_until="networkidle")
    page.get_by_role("button", name="医生", exact=True).click()
    page.get_by_role("button", name="登录系统").click()
    expect(page.get_by_role("alert")).to_contain_text("当前页面加载失败")
    nav = page.locator("aside nav")
    nav.get_by_text("处方审方", exact=True).click()
    expect(page.get_by_role("button", name="开始预检")).to_be_visible()
    nav.get_by_text("检查调度", exact=True).click()
    page.unroute(chart_asset)
    page.get_by_role("button", name="刷新页面").click()
    expect(page.locator(ROUTE_CHART)).to_be_visible(timeout=12000)
    expect(page.locator(".who small")).to_have_text("医生")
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
        expect(page.locator(".who small")).to_have_text(role)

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
        expect(page.locator("aside")).to_have_count(0)
        assert token() == original and expired() == 0
        button("重新验证").click()
        expect(page.locator(".who small")).to_have_text("患者")

    # 挂起旧账号发出的目录请求。在同一文档内退出并登录另一个账号，再放回旧 401。
    delayed = []
    page.route("**/api/v1/scheduling/exam-items", lambda route: delayed.append(route), times=1)
    with page.expect_request("**/api/v1/scheduling/exam-items"):
        page.reload()
    button("退出登录").click()
    sign_in("医生")
    expect(page.locator(ROUTE_CHART)).to_be_visible()
    latest = token()
    assert latest and latest != original and len(delayed) == 1
    with page.expect_response(lambda r: r.status == 401):
        delayed[0].fulfill(status=401, json={"code": 401, "message": "旧会话"})
    page.wait_for_load_state("networkidle")
    expect(page.locator(".who small")).to_have_text("医生")
    assert token() == latest and expired() == 0

    page.route(me, lambda r: r.fulfill(status=401, json={"code": 401}), times=1)
    page.reload()
    expect(button("登录系统")).to_be_visible()
    assert token() is None and expired() == 1
    print("断网、403、500 保留会话并重试，迟到 401 不影响新会话，当前 401 退出一次，均通过")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=4173, help="本机 Vite preview 端口")
    parser.add_argument("--doctor", action="store_true", help="同时检查医生工作站")
    parser.add_argument("--analytics", action="store_true", help="同时检查看板图表和角色权限")
    args = parser.parse_args()
    required = set()
    if args.doctor:
        required.add("医生工作站")
    if args.analytics:
        required.add("运营看板")
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="msedge", headless=True)
        try:
            for role in MENUS:
                page = browser.new_page(viewport={"width": 1366, "height": 850})
                try:
                    check_role(page, role, args.port, required)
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
