# Branding

**English** | [한국어](README.ko.md)

The launcher art of the SC:R mod.

- [Files](#files)
- [Exporting PNG](#exporting-png)

## Files

| Source | Size | Use | PNG exports |
|---|---|---|---|
| `icon.svg` | 512 x 512 | launcher icon | `scr-client/src/main/resources/meta/icon.png` |
| `banner.svg` | 1740 x 256 | launcher banner | `scr-client/src/main/resources/meta/banner.png` |
| `banner-wide.svg` | 950 x 150 | wide banner | `banner-wide-950x150.png`, `banner-wide-1900x300.png` |

The mod jar carries the icon and banner PNG of `scr-client`.

## Exporting PNG

The SVGs use masks and filters. Render them with a browser engine, not with ImageMagick's built-in SVG renderer.

1. For a size `W x H`, write a page next to the SVG that shows it at that size:

   ```html
   <!doctype html><html><body style="margin:0;background:transparent"><img src="<image>.svg" width="W" height="H" style="display:block"></body></html>
   ```

2. Take a transparent screenshot of the page with a Chromium-based browser (Chrome, Chromium or Edge) in headless mode:

   ```text
   <browser> --headless=new --disable-gpu --hide-scrollbars --allow-file-access-from-files --default-background-color=00000000 --window-size=W,H --screenshot=<out>.png <page>.html
   ```
