# Скриншоты веб-интерфейса прошивки, запущенной в QEMU (http://127.0.0.1:8080)
import asyncio, sys
from playwright.async_api import async_playwright

BASE = "http://127.0.0.1:8080/cgi-bin/luci"
OUT = sys.argv[1]
EXTRA = len(sys.argv) > 2 and sys.argv[2] == "extra"

async def login(page):
    await page.goto(BASE + "/", wait_until="networkidle")
    if await page.locator("input[name=luci_password]").count():
        await page.fill("input[name=luci_username]", "root")
        await page.fill("input[name=luci_password]", "")
        await page.click("button.btn.cbi-button-positive, .cbi-button-apply, button[type=submit]")
        await page.wait_for_load_state("networkidle")

async def main():
    async with async_playwright() as p:
        b = await p.chromium.launch()
        for name, vp in (("desktop", {"width": 1280, "height": 900}), ("mobile", {"width": 412, "height": 915})):
            ctx = await b.new_context(viewport=vp, device_scale_factor=2 if name == "mobile" else 1, locale="ru-RU")
            page = await ctx.new_page()
            try:
                await shoot(name, page)
            except Exception:
                await page.screenshot(path=f"{OUT}/error-{name}.png", full_page=True)
                open(f"{OUT}/error-{name}.html", "w").write(await page.content())
                raise
            await ctx.close()
        await b.close()

async def shoot(name, page):
            if EXTRA:
                await login(page)
                for pg in ("vpn", "countries", "routing", "account"):
                    await page.goto(BASE + "/admin/blackdemon/" + pg, wait_until="networkidle")
                    await page.wait_for_timeout(3000)
                    await page.screenshot(path=f"{OUT}/router-{pg}-{name}.png", full_page=True)
                if name == "mobile":
                    await page.click(".bd-bottom button")
                    await page.wait_for_timeout(700)
                    await page.screenshot(path=f"{OUT}/router-menu-mobile.png")
                else:
                    await page.goto(BASE + "/admin/status/overview", wait_until="networkidle")
                    await page.wait_for_timeout(2500)
                    await page.screenshot(path=f"{OUT}/router-status.png", full_page=True)
                return
            if name == "desktop":
                await page.goto(BASE + "/", wait_until="networkidle")
                await page.screenshot(path=f"{OUT}/router-login.png")
            await login(page)
            # первый вход — мастер настройки
            await page.goto(BASE + ("/admin/" if name == "desktop" else "/admin/blackdemon/setup"), wait_until="networkidle")
            await page.wait_for_timeout(2500)
            await page.screenshot(path=f"{OUT}/router-wizard-{name}.png", full_page=True)
            if name == "desktop":
                await page.click("text=Далее")
                await page.wait_for_timeout(500)
                await page.screenshot(path=f"{OUT}/router-wizard-internet.png", full_page=True)
                await page.click("text=Назад")
                await page.click("text=Пропустить мастер")
                await page.wait_for_timeout(2500)
            if name == "mobile":
                await page.goto(BASE + "/admin/blackdemon/vpn", wait_until="networkidle")
                await page.wait_for_timeout(1500)
                await page.click("#bd-burger")
                await page.wait_for_timeout(600)
                await page.screenshot(path=f"{OUT}/router-menu-mobile.png")
            await page.goto(BASE + "/admin/blackdemon/vpn", wait_until="networkidle")
            await page.wait_for_timeout(2500)
            await page.screenshot(path=f"{OUT}/router-blackdemon-{name}.png", full_page=True)
            await page.goto(BASE + "/admin/blackdemon/firmware", wait_until="networkidle")
            await page.wait_for_timeout(4000)
            await page.screenshot(path=f"{OUT}/router-firmware-{name}.png", full_page=True)
            if name == "desktop":
                await page.goto(BASE + "/admin/status/overview", wait_until="networkidle")
                await page.wait_for_timeout(2500)
                await page.screenshot(path=f"{OUT}/router-status.png", full_page=True)
                await page.goto(BASE + "/admin/network/network", wait_until="networkidle")
                await page.wait_for_timeout(2500)
                await page.screenshot(path=f"{OUT}/router-network.png", full_page=True)

asyncio.run(main())
