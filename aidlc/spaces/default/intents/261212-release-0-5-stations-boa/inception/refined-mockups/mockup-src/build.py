#!/usr/bin/env python3
"""Builds the Release 0.5 station-board mockup sheets (HTML) and renders them to PNG
with headless Chrome. Run:  python3 build.py   (outputs ../images/*.png)

Tokens come from android/.../ui/theme/Color.kt. Statuses follow US1.2 / AC1.2.5:
On time = cyan, Delayed = amber, Cancelled = magenta, Scheduled = muted.
"""
import os, subprocess, html

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "..", "images")
os.makedirs(OUT, exist_ok=True)

CSS = """
*{box-sizing:border-box;margin:0;padding:0}
:root{--bg:#0B0F1A;--sf:#121826;--cy:#00F0FF;--mg:#FF2BD6;--am:#FFB020;--gn:#3DDC97;--tx:#E8F7FF;--ol:#1E3A5F;--ol2:#56769F;--mu:#8AA4C8}
body{background:#05070d;font-family:Roboto,'Liberation Sans',Arial,sans-serif;color:var(--tx);padding:28px;width:max-content}
h1.title{font-size:20px;font-weight:600;color:var(--cy);margin-bottom:4px}
p.sub{color:var(--mu);font-size:13px;margin-bottom:18px}
.sheetrow{display:flex;gap:30px;align-items:flex-start}
.col{display:flex;flex-direction:column;gap:10px;width:390px}
.cap{color:var(--tx);font-size:14px;font-weight:600}
.cap small{display:block;color:var(--mu);font-weight:400;font-size:12px;margin-top:2px;line-height:16px}
.phone{--k:1;width:390px;height:780px;background:var(--bg);border:2px solid var(--ol);border-radius:30px;overflow:hidden;position:relative;display:flex;flex-direction:column}
.phone.big{--k:1.5}
.sb{height:26px;font-size:11px;color:var(--mu);display:flex;justify-content:space-between;padding:8px 22px 0;flex:none}
.hd{display:flex;align-items:center;padding:4px 8px 0 4px;gap:0;flex:none}
.ib{width:42px;height:44px;display:flex;align-items:center;justify-content:center;color:var(--cy);font-size:20px;flex:none}
.nm{flex:1;font-size:calc(19px*var(--k));font-weight:600;line-height:calc(24px*var(--k));min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.nm.wrap{white-space:normal}
.hd2{display:flex;align-items:center;gap:8px;padding:0 8px 6px 48px;flex:none}
.subt{flex:1;font-size:calc(12.5px*var(--k));color:var(--mu);min-width:0;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
.subt b{color:var(--gn);font-weight:600}
.pill{display:flex;align-items:center;gap:6px;border:1px solid;border-radius:14px;padding:3px 9px;font-size:calc(12px*var(--k));font-weight:600;white-space:nowrap;flex:none}
.pill i{width:8px;height:8px;border-radius:4px;display:block}
.live{color:var(--gn);border-color:var(--gn)}.live i{background:var(--gn)}
.stale{color:var(--am);border-color:var(--am)}.stale i{background:var(--am)}
.cached{color:var(--mu);border-color:var(--mu)}.cached i{background:var(--mu)}
.rf{width:36px;height:36px;border:1px solid var(--ol2);border-radius:18px;display:flex;align-items:center;justify-content:center;color:var(--cy);font-size:16px;flex:none}
.seg{display:flex;margin:2px 14px 0;border:1px solid var(--ol2);border-radius:12px;overflow:hidden;height:calc(44px*var(--k));flex:none}
.seg div{flex:1;display:flex;align-items:center;justify-content:center;font-size:calc(15px*var(--k));color:var(--mu)}
.seg .on{background:#00F0FF22;color:var(--cy);font-weight:700;box-shadow:inset 0 -3px 0 var(--cy)}
.chips{display:flex;gap:8px;padding:10px 14px 8px;overflow:hidden;flex:none}
.chip{border:1px solid var(--ol2);border-radius:18px;min-height:36px;padding:0 13px;display:flex;align-items:center;gap:6px;font-size:calc(14px*var(--k));color:var(--mu);white-space:nowrap}
.chip.on{border-color:var(--cy);color:var(--cy);background:#00F0FF18}
.chip.dim{border-style:dashed;color:var(--mu)}
.disr{margin:0 14px 6px;border:1px solid var(--am);color:var(--am);border-radius:10px;padding:7px 10px;font-size:calc(13px*var(--k));display:flex;justify-content:space-between;gap:8px;flex:none}
.note{margin:0 14px 6px;color:var(--mu);font-size:calc(12.5px*var(--k));flex:none}
.body{flex:1;overflow:hidden;display:flex;flex-direction:column}
.strip{margin:0 14px;padding:7px 4px;color:var(--mu);font-size:calc(13px*var(--k));display:flex;justify-content:space-between;border-bottom:1px dashed var(--ol)}
.strip b{color:var(--cy);font-weight:600}
.now{display:flex;align-items:center;gap:8px;color:var(--cy);font-size:10px;letter-spacing:2px;font-weight:700;padding:6px 14px 2px}
.now:before,.now:after{content:"";flex:1;height:1px;background:#00F0FF55}
.row{position:relative;padding:8px 14px 8px 18px;border-bottom:1px solid #16213a;background:#0E1422}
.row.cx:before{content:"";position:absolute;left:0;top:0;bottom:0;width:5px;background:var(--mg)}
.l1{display:flex;align-items:baseline;gap:8px}
.ts{font-family:'Liberation Mono',monospace;font-weight:700;font-size:calc(19px*var(--k));color:var(--cy);width:calc(56px*var(--k));flex:none}
.te{font-family:'Liberation Mono',monospace;font-size:calc(12.5px*var(--k));width:calc(64px*var(--k));flex:none;color:#7FD6E0}
.te.d{color:var(--am);font-weight:700}
.dst{flex:1;font-size:calc(16px*var(--k));min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.cx .dst{text-decoration:line-through;color:var(--mu)}.cx .ts{color:var(--mu)}
.pl{font-family:'Liberation Mono',monospace;font-weight:700;font-size:calc(15px*var(--k));color:var(--tx);border:1px solid var(--ol2);border-radius:6px;min-width:34px;text-align:center;padding:0 4px;flex:none}
.l2{display:flex;gap:6px;padding-left:0;font-size:calc(12.5px*var(--k));color:var(--mu);margin-top:2px;align-items:center}
.l2 .sp{flex:1}
.st-ok{color:var(--cy);font-weight:700}.st-dl{color:var(--am);font-weight:700}.st-cx{color:var(--mg);font-weight:700}.st-sc{color:var(--mu);font-weight:700}
.l2>*{flex:none}.l2>span:first-child{flex:0 1 auto;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.l2 .hint{flex:0 100 auto;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;color:var(--mu)}.l2 .sp{flex:1}
.big .dst{white-space:normal}.big .l1{align-items:flex-start}
.past .ts,.past .te{color:var(--mu)}
.chips.scr{justify-content:flex-end}
.exp{background:#0E1422;border-bottom:1px solid #16213a;padding:2px 14px 12px 18px}
.cp{padding-left:calc(56px*var(--k) + 8px);font-size:calc(13px*var(--k));line-height:calc(24px*var(--k))}
.cp div{display:flex;gap:8px}.cp div span:first-child{flex:1}.cp .t{font-family:'Liberation Mono',monospace;color:var(--mu)}
.cp .p{opacity:.45}.cp .me{color:var(--cy);font-weight:700}.cp .me .t{color:var(--cy)}
.cp div:before{content:"\\25CF";color:var(--ol);font-size:10px}
.cp .me:before{color:var(--cy)}
.acts{display:flex;gap:10px;padding:8px 0 0 calc(56px*var(--k) + 8px)}
.btn{border:1px solid var(--cy);color:var(--cy);border-radius:10px;height:44px;padding:0 14px;display:flex;align-items:center;font-size:14px;font-weight:600}
.btn.off{border-color:var(--ol2);color:var(--mu)}
.more{margin:10px 14px;height:44px;border:1px solid var(--ol2);border-radius:12px;color:var(--cy);display:flex;align-items:center;justify-content:center;font-size:calc(14px*var(--k));font-weight:600}
.ph{padding:8px 14px 8px 18px;border-bottom:1px solid #16213a;background:#0E1422}
.ph i{display:block;height:14px;border-radius:4px;background:#1a2540;margin:4px 0}
.msg{margin:36px 24px;text-align:center}
.msg h3{font-size:calc(17px*var(--k));font-weight:600;margin-bottom:8px}
.msg p{font-size:calc(14px*var(--k));color:var(--mu);line-height:1.45;margin-bottom:16px}
.msg .btn{display:inline-flex;margin:4px}
.scrim{position:absolute;inset:0;background:#000b}
.sheet{position:absolute;left:0;right:0;bottom:0;background:var(--sf);border-top:2px solid var(--cy);border-radius:24px 24px 0 0;padding:16px 18px 20px}
.sheet h2{font-size:18px;color:var(--cy);margin-bottom:10px;font-weight:600}
.sheet dl{display:grid;grid-template-columns:104px 1fr;gap:8px 8px;font-size:14px;line-height:20px}
.sheet dt{color:var(--mu)}
.menu{position:absolute;right:10px;top:76px;background:var(--sf);border:1px solid var(--ol);border-radius:12px;padding:6px 0;width:190px;font-size:15px}
.menu div{padding:12px 16px}
.nbh{padding:8px 16px;color:var(--cy);font-size:28px;font-weight:600;line-height:34px}
.lbl{padding:6px 16px;color:var(--mu);font-size:13px;letter-spacing:1px;text-transform:uppercase}
.card{margin:0 16px 8px;background:var(--sf);border-radius:12px;padding:16px}
.card h3{font-size:19px;font-weight:600}.card .m{color:var(--mu);font-size:14px;margin-top:2px}
.here{color:var(--gn);font-weight:700;font-size:13px;border:1px solid var(--gn);border-radius:10px;padding:1px 8px;margin-left:8px;white-space:nowrap}
.peek{margin-top:10px;padding-top:10px;border-top:1px solid var(--ol);font-size:14px;display:flex;gap:10px;align-items:baseline}
.peek .ts{font-size:17px;width:auto}
.srow{margin:0 16px 8px;background:var(--sf);border-radius:10px;padding:12px 16px;display:flex;justify-content:space-between}
.srow span:last-child{color:var(--mu)}
"""

def esc(s):
    return html.escape(s)

def phone(inner, time="18:40", cls="", overlay=""):
    return (f'<div class="phone {cls}"><div class="sb"><span>{time}</span><span>5G &#9646;&#9646;&#9646;</span></div>'
            f'{inner}{overlay}</div>')

def header(name="Birmingham New Street", sub="BHM &middot; 320 m &middot; <b>You're here</b>", star=True,
           pill=("live", "Live &middot; 12 s"), big=False, refresh=True):
    pill_html = "" if pill is None else f'<div class="pill {pill[0]}"><i></i>{pill[1]}</div>'
    rf_html = '<div class="rf">&#10227;</div>' if refresh else ""
    star_ch = "&#9733;" if star else "&#9734;"
    return (f'<div class="hd"><div class="ib">&#8249;</div><div class="nm{" wrap" if big else ""}">{esc(name)}</div>'
            f'<div class="ib" style="color:var(--am)">{star_ch}</div><div class="ib">&#8942;</div></div>'
            f'<div class="hd2"><div class="subt">{sub}</div>{pill_html}{rf_html}</div>')

def seg(sel="Departures"):
    a = "on" if sel == "Departures" else ""
    b = "on" if sel == "Arrivals" else ""
    return f'<div class="seg"><div class="{a}">Departures</div><div class="{b}">Arrivals</div></div>'

def chips(active="All", dim=(), calling="Calling at&hellip;", toward="Toward &#9733;", scrolled=False):
    items = [("All", "All"), ("T", toward), ("N", "Next 60 min"), ("C", calling)]
    out = ""
    for key, label in items:
        c = "chip"
        if (key == "All" and active == "All") or active == key: c += " on"
        if key in dim: c += " dim"
        if key == "C" and active == "C": label = label + " &#10005;"
        out += f'<div class="{c}">{label}</div>'
    return f'<div class="chips{" scr" if scrolled else ""}">{out}</div>'

def row(ts, dest, plat, op, status, exp=None, delay=None, cx=False, chevron=True, hint=None):
    if cx:
        te = f'<div class="te"></div>'
        st = '<span class="st-cx">Cancelled</span>'
        chev = ""
    else:
        if exp is None:
            te = '<div class="te">&mdash;</div>'
        elif delay:
            te = f'<div class="te d">{exp} +{delay}</div>'
        else:
            te = f'<div class="te">{exp}</div>'
        cls = {"On time": "st-ok", "Delayed": "st-dl", "Scheduled": "st-sc"}[status]
        st = f'<span class="{cls}">{status}</span>'
        chev = '<span>&#8964;</span>' if chevron else ""
    h = f'<span>&middot;</span><span class="hint">{hint}</span>' if hint else ""
    return (f'<div class="row{" cx" if cx else ""}"><div class="l1"><div class="ts">{ts}</div>{te}'
            f'<div class="dst">{esc(dest)}</div><div class="pl">{plat}</div></div>'
            f'<div class="l2"><span>{esc(op)}</span>{h}<span>&middot;</span>{st}<span class="sp"></span>{chev}</div></div>')

WMR = "West Midlands Railway"
LNR = "London Northwestern"

def rows_default(hint=False):
    return (row("18:42", "Wolverhampton", "4", WMR, "On time", exp="18:42") +
            row("18:46", "Redditch", "9B", WMR, "Delayed", exp="18:50", delay=4, hint=("via Five Ways, Selly Oak" if hint else None)) +
            row("18:48", "Lichfield Trent Valley", "11A", WMR, "Scheduled", hint=("via Aston, Gravelly Hill" if hint else None)) +
            row("18:52", "Stratford-upon-Avon", "&mdash;", WMR, "", cx=True) +
            row("18:55", "London Euston", "1", LNR, "On time", exp="18:55") +
            row("19:02", "Four Oaks", "6", WMR, "On time", exp="19:02"))

def body(*parts):
    return '<div class="body">' + "".join(parts) + "</div>"

def placeholder(n=5):
    return "".join('<div class="ph"><i style="width:60%"></i><i style="width:35%;height:10px"></i></div>' for _ in range(n))

def sheet(title, sub, cols, fname):
    inner = "".join(f'<div class="col">{p}<div class="cap">{c}</div></div>' if False else
                    f'<div class="col">{p}<div class="cap">{cap}<small>{note}</small></div></div>'
                    for p, cap, note in cols)
    doc = (f'<!doctype html><html><head><meta charset="utf-8"><style>{CSS}</style></head><body>'
           f'<h1 class="title">{title}</h1><p class="sub">{sub}</p><div class="sheetrow">{inner}</div></body></html>')
    hp = os.path.join(HERE, fname + ".html")
    open(hp, "w").write(doc)
    n = len(cols)
    w = 56 + n * 390 + (n - 1) * 30
    png = os.path.abspath(os.path.join(OUT, fname + ".png"))
    subprocess.run(["google-chrome", "--headless=new", "--no-sandbox", "--disable-gpu", "--hide-scrollbars",
                    "--force-device-scale-factor=2", f"--window-size={w},1010", f"--screenshot={png}",
                    "file://" + hp], check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    print("wrote", png)

# ---------- Sheet 1: core board ----------
s1_a = phone(header() + seg() + chips() +
             body('<div class="strip"><span>Earlier &middot; 3 trains</span><b>Show</b></div>',
                  '<div class="now">NOW</div>', rows_default(), '<div class="more">Show more</div>'))
s1_b = phone(header() + seg() + chips() +
             body('<div class="now">NOW</div>',
                  row("18:42", "Wolverhampton", "4", WMR, "On time", exp="18:42"),
                  '<div class="row"><div class="l1"><div class="ts">18:46</div><div class="te d">18:50 +4</div><div class="dst">Redditch</div><div class="pl">9B</div></div>'
                  '<div class="l2"><span>' + WMR + '</span><span>&middot;</span><span class="st-dl">Delayed</span><span class="sp"></span><span>&#8963;</span></div></div>'
                  '<div class="exp"><div class="cp">'
                  '<div class="me"><span>Birmingham New Street (here)</span><span class="t">18:46 &rarr; 18:50</span></div>'
                  '<div><span>Five Ways</span><span class="t">18:50 &rarr; 18:54</span></div>'
                  '<div><span>University</span><span class="t">18:54 &rarr; 18:58</span></div>'
                  '<div><span>Selly Oak</span><span class="t">18:57 &rarr; 19:01</span></div>'
                  '<div><span>Bournville</span><span class="t">19:00 &rarr; 19:04</span></div>'
                  '<div><span>Redditch</span><span class="t">19:31 &rarr; 19:35</span></div></div>'
                  '<div class="acts"><div class="btn">Track train</div><div class="btn off">Alert &middot; Coming soon</div></div></div>',
                  row("18:48", "Lichfield Trent Valley", "11A", WMR, "Scheduled"),
                  row("18:52", "Stratford-upon-Avon", "&mdash;", WMR, "", cx=True),
                  row("18:55", "London Euston", "1", LNR, "On time", exp="18:55")))
s1_c = phone(header(star=True) + seg() + chips() + body('<div class="now">NOW</div>', rows_default()),
             overlay='<div class="scrim"></div><div class="menu"><div>Station info</div></div>'
                     '<div class="sheet" style="height:380px"><h2>Station info</h2><dl>'
                     '<dt>Code</dt><dd>BHM</dd><dt>Operator</dt><dd>Network Rail &middot; NR</dd>'
                     '<dt>Address</dt><dd>Station Street<br>Birmingham<br>B2 4QA</dd>'
                     '<dt>Step-free</dt><dd>Category A, whole station</dd><dt>Access</dt><dd>Boarding ramp available<br>Accessible toilets available<br>Wheelchairs available</dd></dl>'
                     '<div style="color:var(--cy);margin-top:12px;font-weight:600">Open station map</div></div>')
sheet("Station board &mdash; core layout (US1.1, US1.2, US2.1, US3.5, US3.7)",
      "Dark neon theme kept. Rows are LED-style lines, not cards. Delayed = amber, Cancelled = magenta strip + struck-through destination, status always a word.",
      [(s1_a, "1 &middot; Live board", "Header with pin star and overflow; freshness pill + refresh beside the subtitle; switch and chips pinned; Earlier strip collapsed; 3+ rows visible."),
       (s1_b, "2 &middot; Row expanded", "Calling points with booked &rarr; expected times, this station marked, passed stops dimmed. Track train, Alert disabled (&ldquo;Coming soon&rdquo;). Several rows may be open."),
       (s1_c, "3 &middot; Station info", "Address, accessibility and map link move from the page into a bottom sheet opened from the overflow menu (&ldquo;Station info&rdquo; is its only item).")],
      "01-board-core")

# ---------- Sheet 2: load / error / empty states ----------
s2_a = phone(header(pill=("cached", "Still loading&hellip;"), sub="BHM &middot; 320 m &middot; <b>You're here</b>") + seg() + chips() +
             body(placeholder(6)))
s2_b = phone(header(pill=None, sub="BHM &middot; 320 m &middot; <b>You're here</b>") + seg() + chips() +
             body('<div class="msg"><h3>Couldn&rsquo;t load the board.</h3><p>Check your connection.</p><div class="btn">Try again</div></div>'))
s2_c = phone(header(name="Hampton-in-Arden", sub="HIA", star=False, pill=None, refresh=False) +
             body('<div class="msg"><h3>No timetable data for this station</h3><p>The timetable covers West Midlands Trains only.</p><div class="btn">Search stations</div></div>'))
s2_d = phone(header(name="Birmingham Moor Street", sub="BMO &middot; 1.1 km", star=False, pill=("live", "Live &middot; 8 s")) + seg() + chips() +
             body('<div class="strip"><span>Earlier &middot; 14 trains</span><b>Show</b></div>',
                  '<div class="msg"><h3>No more departures today</h3><p>Arrivals still has trains. The earlier strip is available above.</p><div class="btn">Show arrivals</div></div>'))
sheet("Station board &mdash; loading, error and empty states (US1.4)",
      "One message at a time, each says what happened and offers one action. Nothing is shown as empty while a load is running.",
      [(s2_a, "1 &middot; Loading", "Placeholder rows; header and controls already usable. After 5 s the pill reads &ldquo;Still loading&hellip;&rdquo;."),
       (s2_b, "2 &middot; First load failed", "No saved copy and the request failed, so there is no pill (nothing was loaded). Controls stay, one action."),
       (s2_c, "3 &middot; No data", "Mode switch, chips, pill and refresh are all hidden. Only about 7% of stations have data."),
       (s2_d, "4 &middot; No more today", "Names the other mode when it still has trains; Earlier strip stays available.")],
      "02-board-states")

# ---------- Sheet 3: modes and filters ----------
s3_a = phone(header(name="Birmingham New Street") + seg("Arrivals") + chips(dim=("T", "C")) +
             body('<div class="note">Departures only: Toward &#9733; and Calling at</div>', '<div class="strip"><span>Earlier arrivals &middot; 3 trains</span><b>Show</b></div>', '<div class="now">NOW</div>',
                  row("18:41", "from Wolverhampton", "5", WMR, "On time", exp="18:41"),
                  row("18:47", "from Redditch", "9A", WMR, "Delayed", exp="18:52", delay=5),
                  row("18:53", "from London Euston", "3", LNR, "On time", exp="18:53"),
                  row("19:00", "from Four Oaks", "&mdash;", WMR, "Scheduled")))
s3_b = phone(header() + seg() + chips(active="N") +
             body('<div class="strip"><span>Earlier &middot; 2 trains</span><b>Hide</b></div>'
                  '<div class="row past"><div class="l1"><div class="ts">17:58</div><div class="te">17:58</div><div class="dst">Walsall</div><div class="pl">7</div></div><div class="l2"><span>' + WMR + '</span><span>&middot;</span><span class="st-ok">On time</span></div></div>'
                  '<div class="row cx past"><div class="l1"><div class="ts">18:20</div><div class="te"></div><div class="dst">Cross City Lichfield</div><div class="pl">&mdash;</div></div><div class="l2"><span>' + WMR + '</span><span>&middot;</span><span class="st-cx">Cancelled</span></div></div>'
                  '<div class="strip" style="border:0"><b>Show earlier</b><span></span></div>',
                  '<div class="now">NOW</div>', rows_default(hint=True)))
s3_c = phone(header() + seg() + chips(active="C", calling="Calling at Walsall", scrolled=True) +
             body('<div class="msg"><h3>No trains from here stop at Walsall.</h3><p>Only trains that stop there are shown.</p><div class="btn">Clear filter</div></div>'))
sheet("Station board &mdash; modes and filters (US3.1 to US3.4)",
      "Departures/Arrivals switch and chips are one pinned block. One chip active at a time; the filter resets when leaving the station.",
      [(s3_a, "1 &middot; Arrivals", "Origin shown as &ldquo;from &hellip;&rdquo;; the Earlier arrivals strip is still there. Filters that need Departures get a dashed outline and a note, and the selection resets to All."),
       (s3_b, "2 &middot; Next 60 min, Earlier strip open", "Strip pages back an hour at a time (past rows use the muted text colour, not transparency). The optional calling hint (&ldquo;via &hellip;&rdquo;, US3.8, Could Have) sits after the operator and is the first thing to shorten."),
       (s3_c, "3 &middot; Calling at, no match", "The active chip scrolls into view so its close mark is visible; long station names are cut with an ellipsis before the mark. The message names the filter and offers Clear filter.")],
      "03-board-modes")

# ---------- Sheet 4: freshness, scale, Nearby ----------
s4_a = phone(header(pill=("stale", "Stale &middot; 3 min"), star=True) + seg() + chips(active="T") +
             '<div class="disr"><span>Disruption affecting Birmingham New Street</span><span>&#10005;</span></div>'
             '<div class="note">Showing trains toward your 5 latest pins &middot; 1 pinned station couldn&rsquo;t be checked</div>' +
             body('<div class="now">NOW</div>',
                  row("18:42", "Wolverhampton", "4", WMR, "On time", exp="18:42"),
                  row("18:46", "Redditch", "9B", WMR, "Delayed", exp="18:50", delay=4),
                  row("18:55", "London Euston", "1", LNR, "On time", exp="18:55")))
s4_b = phone(header(name="Birmingham New Street", big=True, sub="BHM &middot; 320 m &middot; <b>You're here</b>", pill=("live", "Live")) + seg() + chips() +
             body('<div class="now">NOW</div>',
                  row("18:42", "Wolverhampton", "4", WMR, "On time", exp="18:42"),
                  row("18:46", "Redditch", "9B", WMR, "Delayed", exp="18:50", delay=4),
                  row("18:48", "Lichfield Trent Valley", "11A", WMR, "Scheduled")), cls="big")
s4_c = phone('<div class="hd"><div class="nm" style="padding-left:16px;color:var(--cy);font-size:24px">Nearby</div><div class="ib">&#128269;</div><div class="ib">&#10227;</div></div>'
             '<div class="lbl">Closest</div>'
             '<div class="card"><div style="display:flex;align-items:center"><h3>Birmingham New Street</h3><span class="here">You&rsquo;re here</span></div>'
             '<div class="m">BHM &middot; 320 m</div>'
             '<div class="peek"><span class="ts">18:42</span><span>Wolverhampton</span><span class="pl">4</span></div></div>'
             '<div class="lbl">Other nearby</div>'
             '<div class="srow"><span>Birmingham Moor Street</span><span>1.1 km</span></div>'
             '<div class="srow"><span>Birmingham Snow Hill</span><span>1.3 km</span></div>'
             '<div class="srow"><span>Five Ways</span><span>1.9 km</span></div>'
             '<div class="srow"><span>Jewellery Quarter</span><span>2.2 km</span></div>')
sheet("Station board &mdash; freshness, text scale and Nearby (US2.1, US2.3, US3.6, US4.1, US4.2, NFR2)",
      "Stale keeps the last good rows. Text scale 1.5&times; keeps time, destination and status visible. Nearby gets the &ldquo;You&rsquo;re here&rdquo; badge and a one-line next-train peek.",
      [(s4_a, "1 &middot; Stale, Toward &#9733;, disruption chip", "Amber Stale pill with age; dismissible one-line chip; note for the 5-pin limit and a failed pin."),
       (s4_b, "2 &middot; 1.5&times; font scale", "Rows grow. The destination wraps to two lines; on line two the operator name is cut with an ellipsis first. Time, destination and status always stay visible. Checked by the UI test in US5.10."),
       (s4_c, "3 &middot; Nearby", "Peek shows the next non-cancelled departure for the closest station only; omitted if none or on failure. Existing Closest / Other nearby structure kept.")],
      "04-board-freshness-scale-nearby")
