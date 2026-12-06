# Скриншоты веб-интерфейса прошивки, запущенной в QEMU (http://127.0.0.1:8080)
import asyncio, sys
from playwright.async_api import async_playwright

BASE = "http://127.0.0.1:8080/cgi-bin/luci"
OUT = sys.argv[1]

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
            if name == "desktop":
                await page.goto(BASE + "/", wait_until="networkidle")
                await page.screenshot(path=f"{OUT}/router-login.png")
            await login(page)
            await page.goto(BASE + "/admin/blackdemon", wait_until="networkidle")
            await page.wait_for_timeout(2500)
            await page.screenshot(path=f"{OUT}/router-blackdemon-{name}.png", full_page=True)
            if name == "desktop":
                await page.goto(BASE + "/admin/status/overview", wait_until="networkidle")
                await page.wait_for_timeout(2500)
                await page.screenshot(path=f"{OUT}/router-status.png", full_page=True)
                await page.goto(BASE + "/admin/services/podkop", wait_until="networkidle")
                await page.wait_for_timeout(2500)
                await page.screenshot(path=f"{OUT}/router-podkop.png", full_page=True)
            await ctx.close()
        await b.close()

asyncio.run(main())
