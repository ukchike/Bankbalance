"""Generates BankBalance's logo from one shape definition, so the Android vectors and the PNG
preview can't drift apart. Coordinates use the 108x108 adaptive-icon canvas; the launcher's
mask safe zone is the central 66dp circle (21..87), and all foreground art stays inside it."""
import os, sys

RES = sys.argv[1]          # app/src/main/res  (usage: python3 docs/brand/gen_logo.py app/src/main/res docs/brand/bankbalance-logo.svg)
OUT_SVG = sys.argv[2]      # preview svg path

BLUE, INDIGO = "#0A84FF", "#5E5CE6"

def rrect(x, y, w, h, r):
    return (f"M{x + r},{y} H{x + w - r} A{r},{r} 0 0 1 {x + w},{y + r} V{y + h - r} "
            f"A{r},{r} 0 0 1 {x + w - r},{y + h} H{x + r} A{r},{r} 0 0 1 {x},{y + h - r} "
            f"V{y + r} A{r},{r} 0 0 1 {x + r},{y} Z")

# Three stacked account cards (back to front) and a rising balance line on the front card.
cards = [
    (rrect(32, 28, 44, 28, 6), 0.38),
    (rrect(28, 35, 52, 32, 7), 0.62),
    (rrect(24, 43, 60, 38, 8), 1.0),
]
label = rrect(31, 49, 15, 4, 2)                       # a short "account name" bar
spark = "M31,72 L42,64 L51,68 L63,57 L76,51"            # balance trending up
dot = (76, 51, 3.6)

def circle_path(cx, cy, r):
    return f"M{cx - r},{cy} A{r},{r} 0 1 0 {cx + r},{cy} A{r},{r} 0 1 0 {cx - r},{cy} Z"

def vector(body, size=108):
    return (f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            f'    xmlns:aapt="http://schemas.android.com/aapt"\n'
            f'    android:width="{size}dp" android:height="{size}dp"\n'
            f'    android:viewportWidth="108" android:viewportHeight="108">\n{body}</vector>\n')

def gradient_bg(path):
    return (f'    <path android:pathData="{path}">\n'
            f'        <aapt:attr name="android:fillColor">\n'
            f'            <gradient android:type="linear" android:startX="0" android:startY="0"\n'
            f'                android:endX="108" android:endY="108">\n'
            f'                <item android:offset="0" android:color="{BLUE}" />\n'
            f'                <item android:offset="1" android:color="{INDIGO}" />\n'
            f'            </gradient>\n'
            f'        </aapt:attr>\n'
            f'    </path>\n')

def top_rrect(x, y, w, h, r):
    """Rounded top corners, flat bottom: the visible top strip of a card behind another."""
    return (f"M{x},{y + h} V{y + r} A{r},{r} 0 0 1 {x + r},{y} H{x + w - r} "
            f"A{r},{r} 0 0 1 {x + w},{y + r} V{y + h} Z")

def monochrome():
    # Themed icons are tinted using alpha only, so a coloured line on a solid card would vanish.
    # Draw it as line art instead: back cards as visible top strips, front card as an outline.
    body = f'    <path android:fillColor="#FFFFFF" android:fillAlpha="0.45" android:pathData="{top_rrect(32, 28, 44, 15, 6)}" />\n'
    body += f'    <path android:fillColor="#FFFFFF" android:fillAlpha="0.75" android:pathData="{top_rrect(28, 35, 52, 8, 7)}" />\n'
    body += (f'    <path android:strokeColor="#FFFFFF" android:strokeWidth="3.6" android:fillColor="#00000000"\n'
             f'        android:pathData="{rrect(25.8, 44.8, 56.4, 34.4, 7)}" />\n')
    body += f'    <path android:fillColor="#FFFFFF" android:pathData="{label}" />\n'
    body += (f'    <path android:strokeColor="#FFFFFF" android:strokeWidth="4.2"\n'
             f'        android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{spark}" />\n')
    body += f'    <path android:fillColor="#FFFFFF" android:pathData="{circle_path(*dot)}" />\n'
    return body

def foreground(mono=False):
    if mono:
        return monochrome()
    body = ""
    for path, alpha in cards:
        body += f'    <path android:fillColor="#FFFFFF" android:fillAlpha="{alpha}" android:pathData="{path}" />\n'
    accent = "#FFFFFF" if mono else BLUE
    # In the monochrome (themed) icon the front card is cut out instead of coloured.
    label_color = "#FFFFFF" if mono else "#C9DCFF"
    if mono:
        # Themed icons are single-colour; draw the line as a gap by using a darker alpha.
        body += f'    <path android:fillColor="#FFFFFF" android:fillAlpha="0.0" android:pathData="{label}" />\n'
        body += (f'    <path android:strokeColor="#000000" android:strokeAlpha="0.55" android:strokeWidth="4.2"\n'
                 f'        android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{spark}" />\n')
    else:
        body += f'    <path android:fillColor="{label_color}" android:pathData="{label}" />\n'
        body += (f'    <path android:strokeColor="{accent}" android:strokeWidth="4.2"\n'
                 f'        android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{spark}" />\n')
        body += f'    <path android:fillColor="{accent}" android:pathData="{circle_path(*dot)}" />\n'
    return body

full_bg = "M0,0 H108 V108 H0 Z"
files = {
    "drawable/ic_launcher_background.xml": vector(gradient_bg(full_bg)),
    "drawable/ic_launcher_foreground.xml": vector(foreground()),
    "drawable/ic_launcher_monochrome.xml": vector(foreground(mono=True)),
    # Self-contained rounded-square logo for use inside the app and widgets.
    "drawable/ic_logo.xml": vector(gradient_bg(rrect(0, 0, 108, 108, 26)) + foreground(), size=48),
}
adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@drawable/ic_launcher_background" />\n'
            '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
            '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
            '</adaptive-icon>\n')
files["mipmap-anydpi-v26/ic_launcher.xml"] = adaptive
files["mipmap-anydpi-v26/ic_launcher_round.xml"] = adaptive

for rel, content in files.items():
    path = os.path.join(RES, rel)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        f.write(content)
    print("wrote", rel)

# Preview SVG: same shapes, rendered with an iOS-style rounded square mask.
svg_cards = "".join(f'<path d="{p}" fill="#fff" fill-opacity="{a}"/>' for p, a in cards)
svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 108 108">
<defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{BLUE}"/><stop offset="1" stop-color="{INDIGO}"/></linearGradient></defs>
<path d="{rrect(0, 0, 108, 108, 26)}" fill="url(#g)"/>
{svg_cards}
<path d="{label}" fill="#C9DCFF"/>
<path d="{spark}" fill="none" stroke="{BLUE}" stroke-width="4.2" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="{dot[0]}" cy="{dot[1]}" r="{dot[2]}" fill="{BLUE}"/>
</svg>'''
with open(OUT_SVG, "w") as f:
    f.write(svg)
print("wrote", OUT_SVG)
