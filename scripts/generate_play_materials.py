#!/usr/bin/env python3
"""Generate the store icon and feature graphic from the MotoLean visual identity.
Only simulated telemetry is shown; no actual ride data or third-party marks."""
from pathlib import Path
from html import escape
from PIL import Image, ImageDraw, ImageFont
import argparse

BASE = Path(__file__).resolve().parents[1]
OUT = BASE / "artifacts" / "store-media"
OUT.mkdir(parents=True, exist_ok=True)
S = 3
BG = "#0D1016"
RED = "#FF2E43"
CYAN = "#00D4FF"
WHITE = "#F5F7FA"

def icon(size=512):
    im = Image.new("RGB", (size*S, size*S), BG)
    d = ImageDraw.Draw(im)
    k = size*S / 108
    def coords(ls): return tuple(round(x*k) for x in ls)
    def line(ls, color, width):
        pts = [(round(ls[i]*k), round(ls[i+1]*k)) for i in range(0,len(ls),2)]
        w = round(width*k)
        d.line(pts, fill=color, width=w, joint="curve")
        for x,y in (pts[0],pts[-1]): d.ellipse((x-w//2,y-w//2,x+w//2,y+w//2),fill=color)
    def arc(a,b,color,width):
        d.arc(coords((24,36,84,96)), a,b, fill=color, width=round(width*k))
    d.polygon([coords((0,78)), coords((108,28)), coords((108,108)),coords((0,108))], fill="#181E29")
    arc(180,360,"#2A3242",6)
    arc(207,247,CYAN,5)
    arc(270,334,RED,6)
    line((34,69,74,47),WHITE,4.5)
    line((54,66,73,42),RED,4)
    d.ellipse(coords((49,61,59,71)),fill=WHITE)
    d.polygon([coords((54,63.2)),coords((56.8,66)),coords((54,68.8)),coords((51.2,66))],fill=CYAN)
    return im.resize((size,size),Image.Resampling.LANCZOS)

def font(size,bold=False):
    return ImageFont.truetype("DejaVuSans-Bold.ttf" if bold else "DejaVuSans.ttf",size*S)

def graphic():
    im = Image.new("RGB",(1024*S,500*S),BG)
    d = ImageDraw.Draw(im)
    def pt(x,y): return (x*S,y*S)
    def rect(b): return tuple(v*S for v in b)
    d.polygon([pt(643,0),pt(1024,0),pt(1024,500),pt(495,500)],fill="#151D28")
    for x in range(660,1280,48):
        d.line([pt(x,0),pt(x-145,500)],fill="#202B38",width=2*S)
    d.rounded_rectangle(rect((65,61,170,166)),radius=22*S,fill="#1B2633")
    logo=icon(105).resize((105*S,105*S),Image.Resampling.LANCZOS)
    mask=Image.new("L",logo.size);ImageDraw.Draw(mask).rounded_rectangle((0,0,logo.width-1,logo.height-1),radius=22*S,fill=255)
    im.paste(logo,pt(65,61),mask)
    d.text(pt(65,193),"MotoLean",font=font(54,True),fill=WHITE)
    d.text(pt(68,270),"Schräglage verstehen.",font=font(29),fill=WHITE)
    d.text(pt(68,313),"Touren analysieren.",font=font(29),fill=WHITE)
    d.rounded_rectangle(rect((68,387,424,438)),radius=12*S,fill="#0E2832")
    d.text(pt(84,400),"GPS • OFFLINE • TELEMETRIE",font=font(19,True),fill=CYAN)
    # Abstract stylised track, not a road map or a real tracked ride.
    track=[(687,407),(755,367),(821,380),(888,332),(872,260),(760,228),(744,160),(807,107),(910,134),(951,85)]
    colors=[CYAN,CYAN,"#63CFDF","#F49A6B",RED,RED,CYAN,CYAN,"#F49A6B"]
    for i,c in enumerate(colors):
        d.line([pt(*track[i]),pt(*track[i+1])], fill="#06090D",width=22*S)
    for i,c in enumerate(colors):
        d.line([pt(*track[i]),pt(*track[i+1])], fill=c,width=11*S)
        for x,y in (track[i],track[i+1]):
            d.ellipse(rect((x-5,y-5,x+5,y+5)),fill=c)
    d.ellipse(rect((track[0][0]-9,track[0][1]-9,track[0][0]+9,track[0][1]+9)),fill=WHITE)
    d.ellipse(rect((track[-1][0]-9,track[-1][1]-9,track[-1][0]+9,track[-1][1]+9)),fill=WHITE)
    return im.resize((1024,500),Image.Resampling.LANCZOS)

def html_policy(source="app/src/main/assets/privacy_de.txt"):
    text=(BASE/source).read_text(encoding="utf-8").strip()
    parts=text.split("\n\n")
    first=parts[0].splitlines()
    blocks=[f"<h1>{escape(first[0])}</h1>",f"<p class='date'>{escape(first[1])}</p>"]
    for block in parts[1:]:
        lines=block.splitlines()
        blocks.append("<section><h2>"+escape(lines[0])+"</h2><p>"+escape("\n".join(lines[1:]))+"</p></section>")
    return """<!doctype html>
<html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>MotoLean – Datenschutz</title><style>
:root{color-scheme:light dark}body{font:16px/1.65 system-ui,sans-serif;max-width:760px;margin:auto;padding:28px 20px 60px}h1{line-height:1.2;font-size:2rem}h2{font-size:1.16rem;margin-top:1.7em}p{white-space:pre-line}.date{opacity:.75}a{color:inherit}section{border-top:1px solid #88909b45}
</style></head><body><main>
"""+"\n".join(blocks)+"\n</main></body></html>\n"

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("--check-policy",action="store_true")
    args=parser.parse_args()
    policy=BASE/"docs/privacy.html"
    for target, source in [(policy, "app/src/main/assets/privacy_de.txt"),
                            (BASE/"docs/privacy-play-test.html", "app/src/play/assets/privacy_de.txt")]:
        if args.check_policy:
            assert target.read_text(encoding="utf-8")==html_policy(source), f"Privacy mismatch: {target}"
        else:
            target.write_text(html_policy(source), encoding="utf-8")
    icon().save(OUT/"app-icon-512.png",optimize=True)
    graphic().save(OUT/"feature-graphic-1024x500.png",optimize=True)
    print("Play Store media generated:",OUT)
