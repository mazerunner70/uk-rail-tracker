# MCA field analysis — `RJTTF012MCA-20261106.txt`

- Source file: `/home/william/code/personal/2025/uk-rail-tracker/apps/local-timetable/mca/RJTTF012MCA-20261106.txt`
- Lines read: 8,833,479
- Field positions follow **RSPS5046 P-04-02** (1-based CIF columns shown as `start–end`).
- Parser column refers to `apps/local-timetable` consumers: `server/src/cif.ts`, `mcaLoadSteps.ts`, `headerGate.ts`, `lambda/schematic_process/mca_journeys.py`.
- Coded fields list observed distinct values (blank collapsed). Full list when ≤60 distinct; otherwise top 40.
- Place-name fields (TIPLOC / CRS / NLC / STANOX / location descriptions) and train-time fields are **not** listed — only labelled with distinct counts.

## Record type counts

| Record | Title | Count | Notes |
| --- | --- | ---: | --- |
| `LI` | Intermediate Location | 6,932,028 | mca_journeys.py keeps TIPLOC only for layout; cif.ts also keeps public times. |
| `BS` | Basic Schedule | 513,719 |  |
| `BX` | Basic Schedule Extra Details | 423,591 |  |
| `LO` | Origin Location | 423,591 |  |
| `LT` | Terminating Location | 423,591 |  |
| `CR` | Changes En Route | 98,433 | CR precedes the LI it modifies. Local parsers skip CR entirely. |
| `TI` | TIPLOC Insert | 12,114 | Full MCA files carry TI inserts; TA/TD appear on update (CFA) files. |
| `AA` | Association | 6,410 | Associations are ignored for journey building. TS tipCrs set incorrectly includes 'AA' — CRS at cols 54–56 on AA is filler noise. |
| `HD` | Header | 1 |  |
| `ZZ` | Trailer | 1 |  |

## `HD` — Header (1 rows)

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant HD | yes — headerGate / accept_header | 1 | 1 | `HD`×1 |
| File Identity | 3–22 | Feed file identity string | no | 1 | 1 | `TPS.UCFCATE.PD110719`×1 |
| Date of Extract | 23–28 | Extract date ddmmyy | no | 1 | 1 | `190711`×1 |
| Time of Extract | 29–32 | Extract time hhmm | no | 1 | 1 | `2108`×1 |
| Current File Reference | 33–39 | Unique file reference (often DFTTISS); fallback sequence source | partial — Used only when filename has no RJTTFnnn token | 1 | 1 | `DFTTISX`×1 |
| Last-file-reference | 40–46 | Previous file reference | no | 0 | 1 | `(blank)`×1 |
| Update Indicator | 47–47 | F=full extract, U=update | yes — Must be F or U to accept the file | 1 | 1 | `F`×1 |
| Version | 48–48 | CIF software version id | no | 1 | 1 | `A`×1 |
| Extract start date | 49–54 | Often hardcoded quirk on full refresh | no | 1 | 1 | `190711`×1 |
| Extract end date | 55–60 | Often hardcoded quirk on full refresh | no | 1 | 1 | `300912`×1 |
| Spare | 61–80 | Unused padding | no | 0 | 1 | `(blank)`×1 |

### `HD` value detail

#### Record Identity (cols 1–2) — parser: **yes**

Parser note: headerGate / accept_header

- `HD` × 1 — see field meaning

#### File Identity (cols 3–22) — parser: **no**

- `TPS.UCFCATE.PD110719` × 1 — free text

#### Date of Extract (cols 23–28) — parser: **no**

- `190711` × 1 — see field meaning

#### Time of Extract (cols 29–32) — parser: **no**

- `2108` × 1 — clock time (HHMM, optional H half-minute on working times)

#### Current File Reference (cols 33–39) — parser: **partial**

Parser note: Used only when filename has no RJTTFnnn token

- `DFTTISX` × 1 — see field meaning

#### Last-file-reference (cols 40–46) — parser: **no**

- `(blank)` × 1 — (blank / unused in this row)

#### Update Indicator (cols 47–47) — parser: **yes**

Parser note: Must be F or U to accept the file

- `F` × 1 — Full extract

#### Version (cols 48–48) — parser: **no**

- `A` × 1 — see field meaning

#### Extract start date (cols 49–54) — parser: **no**

- `190711` × 1 — see field meaning

#### Extract end date (cols 55–60) — parser: **no**

- `300912` × 1 — see field meaning

## `TI` — TIPLOC Insert (12,114 rows)

Full MCA files carry TI inserts; TA/TD appear on update (CFA) files.

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant TI | yes — Record routed for tipCrs map | 12,114 | 1 | `TI`×12114 |
| TIPLOC code | 3–9 | Timing point location (4–7 chars, space-padded) | yes — tipCrs key | 12,114 | 12114 | _place names (TIPLOC codes)_ (not listed)<br>12,114 distinct; 0 blank |
| Capitals | 10–11 | TIPLOC capitalisation hints (ignore for planners) | no | 12,114 | 46 | `00`×7643<br>`08`×747<br>`56`×705<br>`48`×685<br>`32`×586<br>`24`×441<br>`16`×313<br>`04`×199<br>… |
| National Location Code | 12–17 | NLC | no | 12,114 | 12114 | _place names (NLC codes)_ (not listed)<br>12,114 distinct; 0 blank |
| NLC Check Character | 18–18 | NLC check digit/char | no | 12,114 | 23 | `B`×561<br>`A`×559<br>`V`×557<br>`C`×550<br>`H`×544<br>`U`×539<br>`Z`×529<br>`F`×528<br>… |
| TPS Description | 19–44 | Long location name from TPS | no | 12,114 | 12080 | _place names_ (not listed)<br>12,080 distinct; 0 blank |
| STANOX | 45–49 | TOPS STANOX location code | no | 12,114 | 10704 | _place names (STANOX codes)_ (not listed)<br>10,704 distinct; 0 blank |
| PO MCP Code | 50–53 | Historic Post Office location code (often unused) | no | 12,114 | 96 | `␣␣␣0`×12015<br>`2857`×2<br>`2858`×2<br>`2956`×2<br>`2957`×2<br>`2800`×1<br>`3002`×1<br>`3025`×1<br>… |
| CRS Code | 54–56 | 3-letter CRS station code | yes — tipCrs value when A–Z×3 | 3,580 | 3580 | _place names (CRS codes)_ (not listed)<br>3,580 distinct; 8,534 blank |
| Description | 57–72 | LENNON short description | no | 2,827 | 2827 | _place names_ (not listed)<br>2,827 distinct; 9,287 blank |
| Spare | 73–80 | Unused padding | no | 0 | 1 | `(blank)`×12114 |

### `TI` value detail

#### Record Identity (cols 1–2) — parser: **yes**

Parser note: Record routed for tipCrs map

- `TI` × 12,114 — see field meaning

#### TIPLOC code (cols 3–9) — parser: **yes**

Parser note: tipCrs key

- _place names (TIPLOC codes)_ — literals not listed
- Distinct: **12,114**; non-blank rows: **12,114**; blank: **0**

#### Capitals (cols 10–11) — parser: **no**

- `00` × 7,643 — see field meaning
- `08` × 747 — see field meaning
- `56` × 705 — see field meaning
- `48` × 685 — see field meaning
- `32` × 586 — see field meaning
- `24` × 441 — see field meaning
- `16` × 313 — see field meaning
- `04` × 199 — see field meaning
- `40` × 184 — see field meaning
- `01` × 121 — see field meaning
- `02` × 111 — see field meaning
- `12` × 43 — see field meaning
- `60` × 40 — see field meaning
- `36` × 33 — see field meaning
- `10` × 29 — see field meaning
- `09` × 25 — see field meaning
- `07` × 20 — see field meaning
- `28` × 18 — see field meaning
- `52` × 18 — see field meaning
- `33` × 18 — see field meaning
- `34` × 15 — see field meaning
- `25` × 13 — see field meaning
- `20` × 10 — see field meaning
- `44` × 9 — see field meaning
- `17` × 8 — see field meaning
- `26` × 8 — see field meaning
- `58` × 7 — see field meaning
- `50` × 7 — see field meaning
- `18` × 6 — see field meaning
- `06` × 5 — see field meaning
- `03` × 5 — see field meaning
- `05` × 5 — see field meaning
- `49` × 5 — see field meaning
- `13` × 5 — see field meaning
- `27` × 4 — see field meaning
- `57` × 4 — see field meaning
- `11` × 4 — see field meaning
- `45` × 3 — see field meaning
- `19` × 2 — see field meaning
- `51` × 2 — see field meaning
- `42` × 2 — see field meaning
- `41` × 2 — see field meaning
- `37` × 1 — see field meaning
- `15` × 1 — see field meaning
- `29` × 1 — see field meaning
- `22` × 1 — see field meaning

#### National Location Code (cols 12–17) — parser: **no**

- _place names (NLC codes)_ — literals not listed
- Distinct: **12,114**; non-blank rows: **12,114**; blank: **0**

#### NLC Check Character (cols 18–18) — parser: **no**

- `B` × 561 — see field meaning
- `A` × 559 — see field meaning
- `V` × 557 — see field meaning
- `C` × 550 — see field meaning
- `H` × 544 — see field meaning
- `U` × 539 — see field meaning
- `Z` × 529 — see field meaning
- `F` × 528 — see field meaning
- `N` × 528 — see field meaning
- `E` × 526 — see field meaning
- `T` × 525 — see field meaning
- `Y` × 525 — see field meaning
- `D` × 524 — see field meaning
- `W` × 523 — see field meaning
- `R` × 523 — see field meaning
- `M` × 520 — see field meaning
- `P` × 518 — see field meaning
- `L` × 517 — see field meaning
- `G` × 505 — see field meaning
- `X` × 505 — see field meaning
- `K` × 504 — see field meaning
- `J` × 503 — see field meaning
- `Q` × 501 — see field meaning

#### TPS Description (cols 19–44) — parser: **no**

- _place names_ — literals not listed
- Distinct: **12,080**; non-blank rows: **12,114**; blank: **0**

#### STANOX (cols 45–49) — parser: **no**

- _place names (STANOX codes)_ — literals not listed
- Distinct: **10,704**; non-blank rows: **12,114**; blank: **0**

#### PO MCP Code (cols 50–53) — parser: **no**

- `␣␣␣0` × 12,015 — see field meaning
- `2857` × 2 — see field meaning
- `2858` × 2 — see field meaning
- `2956` × 2 — see field meaning
- `2957` × 2 — see field meaning
- `2800` × 1 — see field meaning
- `3002` × 1 — see field meaning
- `3025` × 1 — see field meaning
- `2806` × 1 — see field meaning
- `2810` × 1 — see field meaning
- `2815` × 1 — see field meaning
- `3071` × 1 — see field meaning
- `␣131` × 1 — see field meaning
- `2818` × 1 — see field meaning
- `3086` × 1 — see field meaning
- `2821` × 1 — see field meaning
- `3053` × 1 — see field meaning
- `2827` × 1 — see field meaning
- `␣␣52` × 1 — see field meaning
- `3128` × 1 — see field meaning
- `2830` × 1 — see field meaning
- `2834` × 1 — see field meaning
- `2826` × 1 — see field meaning
- `2835` × 1 — see field meaning
- `3173` × 1 — see field meaning
- `2838` × 1 — see field meaning
- `2841` × 1 — see field meaning
- `2845` × 1 — see field meaning
- `2840` × 1 — see field meaning
- `2850` × 1 — see field meaning
- `2846` × 1 — see field meaning
- `2851` × 1 — see field meaning
- `2893` × 1 — see field meaning
- `2854` × 1 — see field meaning
- `3247` × 1 — see field meaning
- `2862` × 1 — see field meaning
- `3272` × 1 — see field meaning
- `2871` × 1 — see field meaning
- `2866` × 1 — see field meaning
- `2867` × 1 — see field meaning
- … and **56** more distinct values

#### CRS Code (cols 54–56) — parser: **yes**

Parser note: tipCrs value when A–Z×3

- _place names (CRS codes)_ — literals not listed
- Distinct: **3,580**; non-blank rows: **3,580**; blank: **8,534**

#### Description (cols 57–72) — parser: **no**

- _place names_ — literals not listed
- Distinct: **2,827**; non-blank rows: **2,827**; blank: **9,287**

## `AA` — Association (6,410 rows)

Associations are ignored for journey building. TS tipCrs set incorrectly includes 'AA' — CRS at cols 54–56 on AA is filler noise.

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant AA | partial — mcaLoadSteps wrongly routes AA through parseTiplocCrs | 6,410 | 1 | `AA`×6410 |
| Transaction Type | 3–3 | N/D/R | no | 6,410 | 1 | `N`×6410 |
| Base UID | 4–9 | Through-train UID | no | 6,410 | 1740 | `C01085`×37<br>`W23271`×26<br>`L00150`×22<br>`L00122`×21<br>`W12168`×19<br>`W23291`×19<br>`W23247`×18<br>`W23259`×18<br>… |
| Assoc UID | 10–15 | Other train UID | no | 6,410 | 1669 | `Y02193`×37<br>`W24629`×26<br>`W24656`×22<br>`W12196`×22<br>`L00120`×21<br>`P56489`×21<br>`C01069`×21<br>`W12178`×19<br>… |
| Assoc Start date | 16–21 | yymmdd | no | 6,410 | 150 | `261221`×314<br>`261214`×259<br>`261213`×253<br>`270116`×244<br>`261219`×201<br>`261228`×201<br>`270117`×185<br>`270123`×179<br>… |
| Assoc End date | 22–27 | yymmdd | no | 6,410 | 122 | `261211`×278<br>`261212`×266<br>`270101`×258<br>`270116`×247<br>`270514`×236<br>`261206`×213<br>`270515`×184<br>`270123`×179<br>… |
| Assoc Days | 28–34 | MTWTFSS bit mask (1=runs) | no | 6,410 | 29 | `0000010`×2119<br>`0000001`×1933<br>`1111100`×1001<br>`1111000`×331<br>`0000100`×266<br>`0001000`×151<br>`1000000`×134<br>`1110000`×111<br>… |
| Assoc Cat | 35–36 | JJ join / VV divide / NP next-prev | no | 4,435 | 3 | `JJ`×2280<br>`VV`×2155<br>`(blank)`×1975 |
| Assoc Date Ind | 37–37 | S/N/P midnight handling | no | 4,435 | 3 | `S`×4266<br>`(blank)`×1975<br>`N`×169 |
| Assoc Location | 38–44 | TIPLOC where association occurs | no | 6,410 | 38 | _place names (TIPLOC codes)_ (not listed)<br>38 distinct; 0 blank |
| Base Location Suffix | 45–45 | Space or 2 | no | 0 | 1 | `(blank)`×6410 |
| Assoc Location Suffix | 46–46 | Space or 2 | no | 56 | 2 | `(blank)`×6354<br>`2`×56 |
| Diagram Type | 47–47 | Constant T | no | 6,410 | 1 | `T`×6410 |
| Association Type | 48–48 | P passenger / O operating | no | 4,435 | 2 | `P`×4435<br>`(blank)`×1975 |
| Filler | 49–79 | Unused | no | 0 | 1 | `(blank)`×6410 |
| STP indicator | 80–80 | C/N/O/P like BS | no | 6,410 | 4 | `O`×2535<br>`C`×1975<br>`P`×1245<br>`N`×655 |

### `AA` value detail

#### Record Identity (cols 1–2) — parser: **partial**

Parser note: mcaLoadSteps wrongly routes AA through parseTiplocCrs

- `AA` × 6,410 — see field meaning

#### Transaction Type (cols 3–3) — parser: **no**

- `N` × 6,410 — New

#### Base UID (cols 4–9) — parser: **no**

- `C01085` × 37 — identifier literal
- `W23271` × 26 — identifier literal
- `L00150` × 22 — identifier literal
- `L00122` × 21 — identifier literal
- `W12168` × 19 — identifier literal
- `W23291` × 19 — identifier literal
- `W23247` × 18 — identifier literal
- `W23259` × 18 — identifier literal
- `W23285` × 18 — identifier literal
- `W23298` × 18 — identifier literal
- `C01090` × 18 — identifier literal
- `P55949` × 17 — identifier literal
- `W23235` × 17 — identifier literal
- `W23253` × 17 — identifier literal
- `W23265` × 17 — identifier literal
- `C04568` × 16 — identifier literal
- `C01083` × 16 — identifier literal
- `L00461` × 16 — identifier literal
- `C04565` × 15 — identifier literal
- `G38602` × 15 — identifier literal
- `C01087` × 14 — identifier literal
- `W12134` × 14 — identifier literal
- `W12171` × 14 — identifier literal
- `G38594` × 13 — identifier literal
- `P55946` × 13 — identifier literal
- `Y02117` × 13 — identifier literal
- `P56490` × 13 — identifier literal
- `C04569` × 12 — identifier literal
- `C04494` × 12 — identifier literal
- `C04495` × 12 — identifier literal
- `P89051` × 12 — identifier literal
- `Y39697` × 12 — identifier literal
- `C26352` × 12 — identifier literal
- `C26354` × 12 — identifier literal
- `C26356` × 12 — identifier literal
- `C26361` × 12 — identifier literal
- `C26363` × 12 — identifier literal
- `C26364` × 12 — identifier literal
- `C26366` × 12 — identifier literal
- `C26368` × 12 — identifier literal
- … and **1,700** more distinct values

#### Assoc UID (cols 10–15) — parser: **no**

- `Y02193` × 37 — identifier literal
- `W24629` × 26 — identifier literal
- `W24656` × 22 — identifier literal
- `W12196` × 22 — identifier literal
- `L00120` × 21 — identifier literal
- `P56489` × 21 — identifier literal
- `C01069` × 21 — identifier literal
- `W12178` × 19 — identifier literal
- `W24681` × 19 — identifier literal
- `W24615` × 18 — identifier literal
- `W24623` × 18 — identifier literal
- `W24664` × 18 — identifier literal
- `W24689` × 18 — identifier literal
- `W24734` × 17 — identifier literal
- `W24619` × 17 — identifier literal
- `W24626` × 17 — identifier literal
- `W24638` × 16 — identifier literal
- `C01175` × 16 — identifier literal
- `G39696` × 15 — identifier literal
- `W12122` × 14 — identifier literal
- `G88184` × 13 — identifier literal
- `W44967` × 13 — identifier literal
- `L31275` × 13 — identifier literal
- `P56244` × 13 — identifier literal
- `C26589` × 12 — identifier literal
- `C26590` × 12 — identifier literal
- `C26591` × 12 — identifier literal
- `C26593` × 12 — identifier literal
- `C26600` × 12 — identifier literal
- `C26602` × 12 — identifier literal
- `C26604` × 12 — identifier literal
- `C26606` × 12 — identifier literal
- `P55863` × 12 — identifier literal
- `P55933` × 12 — identifier literal
- `P55953` × 12 — identifier literal
- `P55978` × 12 — identifier literal
- `P55984` × 12 — identifier literal
- `P55822` × 12 — identifier literal
- `P55853` × 12 — identifier literal
- `P55873` × 12 — identifier literal
- … and **1,629** more distinct values

#### Assoc Start date (cols 16–21) — parser: **no**

- `261221` × 314 — see field meaning
- `261214` × 259 — see field meaning
- `261213` × 253 — see field meaning
- `270116` × 244 — see field meaning
- `261219` × 201 — see field meaning
- `261228` × 201 — see field meaning
- `270117` × 185 — see field meaning
- `270123` × 179 — see field meaning
- `261226` × 178 — see field meaning
- `260518` × 175 — see field meaning
- `261108` × 167 — see field meaning
- `260523` × 128 — see field meaning
- `261114` × 122 — see field meaning
- `261227` × 120 — see field meaning
- `270103` × 117 — see field meaning
- `261121` × 116 — see field meaning
- `261122` × 114 — see field meaning
- `270102` × 113 — see field meaning
- `261115` × 112 — see field meaning
- `270214` × 107 — see field meaning
- `270130` × 106 — see field meaning
- `270220` × 103 — see field meaning
- `261107` × 100 — see field meaning
- `261224` × 97 — see field meaning
- `270215` × 96 — see field meaning
- `261220` × 94 — see field meaning
- `270124` × 94 — see field meaning
- `270131` × 92 — see field meaning
- `261205` × 90 — see field meaning
- `270109` × 90 — see field meaning
- `261129` × 89 — see field meaning
- `261212` × 81 — see field meaning
- `270206` × 80 — see field meaning
- `261109` × 78 — see field meaning
- `260920` × 77 — see field meaning
- `261206` × 75 — see field meaning
- `261116` × 67 — see field meaning
- `261123` × 66 — see field meaning
- `270213` × 64 — see field meaning
- `270221` × 61 — see field meaning
- … and **110** more distinct values

#### Assoc End date (cols 22–27) — parser: **no**

- `261211` × 278 — see field meaning
- `261212` × 266 — see field meaning
- `270101` × 258 — see field meaning
- `270116` × 247 — see field meaning
- `270514` × 236 — see field meaning
- `261206` × 213 — see field meaning
- `270515` × 184 — see field meaning
- `270123` × 179 — see field meaning
- `261226` × 177 — see field meaning
- `261231` × 176 — see field meaning
- `270117` × 166 — see field meaning
- `261108` × 151 — see field meaning
- `261213` × 127 — see field meaning
- `261224` × 126 — see field meaning
- `270509` × 125 — see field meaning
- `270219` × 123 — see field meaning
- `261122` × 122 — see field meaning
- `261114` × 121 — see field meaning
- `261227` × 120 — see field meaning
- `261115` × 117 — see field meaning
- `270103` × 117 — see field meaning
- `261121` × 116 — see field meaning
- `270102` × 115 — see field meaning
- `270131` × 111 — see field meaning
- `270130` × 107 — see field meaning
- `270220` × 104 — see field meaning
- `270214` × 104 — see field meaning
- `261107` × 100 — see field meaning
- `270124` × 96 — see field meaning
- `261205` × 94 — see field meaning
- `261220` × 94 — see field meaning
- `261129` × 92 — see field meaning
- `270109` × 84 — see field meaning
- `261223` × 82 — see field meaning
- `270206` × 79 — see field meaning
- `261113` × 67 — see field meaning
- `270213` × 64 — see field meaning
- `270221` × 64 — see field meaning
- `261106` × 59 — see field meaning
- `261225` × 59 — see field meaning
- … and **82** more distinct values

#### Assoc Days (cols 28–34) — parser: **no**

- `0000010` × 2,119 — runs S
- `0000001` × 1,933 — runs S
- `1111100` × 1,001 — runs MTWTF
- `1111000` × 331 — runs MTWT
- `0000100` × 266 — runs F
- `0001000` × 151 — runs T
- `1000000` × 134 — runs M
- `1110000` × 111 — runs MTW
- `0111000` × 72 — runs TWT
- `0001100` × 68 — runs TF
- `0100000` × 44 — runs T
- `0010000` × 39 — runs W
- `0111100` × 34 — runs TWTF
- `1100000` × 22 — runs MT
- `0011000` × 16 — runs WT
- `0110000` × 13 — runs TW
- `1101100` × 12 — runs MTTF
- `0011100` × 11 — runs WTF
- `0101000` × 9 — runs TT
- `1000100` × 7 — runs MF
- `1110100` × 5 — runs MTWF
- `1011100` × 3 — runs MWTF
- `1111110` × 2 — runs MTWTFS
- `1001000` × 2 — runs MT
- `1011000` × 1 — runs MWT
- `1101000` × 1 — runs MTT
- `0000110` × 1 — runs FS
- `0101100` × 1 — runs TTF
- `1001100` × 1 — runs MTF

#### Assoc Cat (cols 35–36) — parser: **no**

- `JJ` × 2,280 — Join
- `VV` × 2,155 — Divide / split
- `(blank)` × 1,975 — unlisted code in this sample

#### Assoc Date Ind (cols 37–37) — parser: **no**

- `S` × 4,266 — Standard (same calendar day)
- `(blank)` × 1,975 — unlisted code in this sample
- `N` × 169 — Over-next-midnight

#### Assoc Location (cols 38–44) — parser: **no**

- _place names (TIPLOC codes)_ — literals not listed
- Distinct: **38**; non-blank rows: **6,410**; blank: **0**

#### Base Location Suffix (cols 45–45) — parser: **no**

- `(blank)` × 6,410 — (blank / unused in this row)

#### Assoc Location Suffix (cols 46–46) — parser: **no**

- `(blank)` × 6,354 — (blank / unused in this row)
- `2` × 56 — see field meaning

#### Diagram Type (cols 47–47) — parser: **no**

- `T` × 6,410 — Constant T in this feed

#### Association Type (cols 48–48) — parser: **no**

- `P` × 4,435 — Passenger use
- `(blank)` × 1,975 — Blank → treat as operating / ignore for planners

#### STP indicator (cols 80–80) — parser: **no**

- `O` × 2,535 — STP overlay
- `C` × 1,975 — STP cancellation of permanent association
- `P` × 1,245 — Permanent
- `N` × 655 — New STP association

## `BS` — Basic Schedule (513,719 rows)

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant BS | yes — Starts a new schedule draft | 513,719 | 1 | `BS`×513719 |
| Transaction Type | 3–3 | N/D/R | no — Full MCA is effectively all New | 513,719 | 1 | `N`×513719 |
| Train UID | 4–9 | Unique train id (6 chars) | yes — service_guid / journey key | 513,719 | 5000+ | `G01701`×13<br>`G01706`×13<br>`G01702`×12<br>`G01704`×12<br>`G01705`×12<br>`G01703`×11<br>`C15091`×9<br>… |
| Date Runs From | 10–15 | yymmdd start of validity | yes — runDate / date_runs_from | 513,719 | 256 | `261214`×25303<br>`261219`×23853<br>`261213`×21967<br>`261228`×21805<br>`260518`×20225<br>`261226`×20009<br>`260523`×16435<br>`261225`×14496<br>… |
| Date Runs To | 16–21 | yymmdd end of validity | yes — date_runs_to | 513,719 | 151 | `270101`×26418<br>`261212`×25879<br>`261211`×23017<br>`270515`×22940<br>`261206`×22695<br>`270514`×21347<br>`261226`×19671<br>`270509`×14930<br>… |
| Days Run | 22–28 | 7-char MTWTFSS mask | yes — days_run column | 513,719 | 54 | `0000001`×165931<br>`0000010`×163384<br>`1111100`×71247<br>`0000100`×29448<br>`1111000`×14727<br>`1000000`×12729<br>`0001000`×12094<br>`1111110`×7322<br>… |
| Bank Holiday Running | 29–29 | X/E/G or blank | no | 1,313 | 2 | `(blank)`×512406<br>`X`×1313 |
| Train Status | 30–30 | P passenger, F freight, B bus, … | no | 423,591 | 6 | `P`×267455<br>`(blank)`×90128<br>`5`×82561<br>`1`×59792<br>`B`×12663<br>`S`×1120 |
| Train Category | 31–32 | XX express, OO ordinary, … | no | 422,471 | 8 | `OO`×192722<br>`XX`×127452<br>`(blank)`×91248<br>`BR`×83814<br>`BS`×11410<br>`OL`×6522<br>`XZ`×549<br>`XC`×2 |
| Train Identity | 33–36 | Reporting number / headcode face (e.g. 1H23) | no | 423,591 | 6726 | `0B00`×95224<br>`(blank)`×90128<br>`0S00`×1120<br>`2J23`×236<br>`2J22`×232<br>`2J24`×227<br>`2J26`×224<br>`2K16`×212<br>… |
| Headcode | 37–40 | Legacy 4-char headcode | no | 151,995 | 8379 | `(blank)`×361724<br>`RA1␣`×1843<br>`0202`×1094<br>`0101`×940<br>`28␣␣`×400<br>`801␣`×383<br>`34␣␣`×365<br>`A3␣␣`×354<br>… |
| Course Indicator | 41–41 | Not used — always 1 | no | 513,719 | 1 | `1`×513719 |
| Train Service Code | 42–49 | Profit centre / train service code | no | 423,591 | 429 | `(blank)`×90128<br>`21381001`×8420<br>`24744000`×7017<br>`21939001`×6376<br>`21734000`×6305<br>`24743000`×5399<br>`24747000`×5279<br>`25527005`×5000<br>… |
| Business Sector | 50–50 | Now portion suffix for RSID | no | 22,475 | 6 | `(blank)`×491244<br>`Z`×10852<br>`1`×6221<br>`2`×5306<br>`4`×76<br>`0`×20 |
| Power Type | 51–53 | EMU/DMU/HST/… | no | 327,247 | 5 | `EMU`×236030<br>`(blank)`×186472<br>`DMU`×88764<br>`D␣␣`×1310<br>`E␣␣`×1143 |
| Timing Load | 54–57 | Traction timing load class | no | 199,042 | 47 | `(blank)`×314677<br>`S␣␣␣`×26107<br>`E␣␣␣`×18335<br>`700␣`×15935<br>`345␣`×13154<br>`720␣`×12068<br>`378␣`×10988<br>`387␣`×8877<br>… |
| Speed | 58–60 | Max speed (mph) | no | 327,247 | 12 | `(blank)`×186472<br>`100`×144783<br>`075`×94442<br>`090`×37511<br>`125`×26545<br>`110`×13796<br>`045`×6174<br>`140`×2594<br>… |
| Operating Chars | 61–66 | Operating characteristics flags | no | 124,071 | 5 | `(blank)`×389648<br>`D␣␣␣␣␣`×119662<br>`G␣␣␣␣␣`×3578<br>`R␣␣␣␣␣`×422<br>`EP␣␣␣␣`×409 |
| Train Class | 67–67 | Accommodation class indicator | no | 315,227 | 3 | `S`×226070<br>`(blank)`×198492<br>`B`×89157 |
| Sleepers | 68–68 | Sleeper flag | no | 549 | 3 | `(blank)`×513170<br>`B`×422<br>`S`×127 |
| Reservations | 69–69 | A/E/R/S reservation regime | no | 170,922 | 4 | `(blank)`×342797<br>`S`×140747<br>`A`×18448<br>`R`×11727 |
| Connect Indicator | 70–70 | Not used — always blank | no | 0 | 1 | `(blank)`×513719 |
| Catering Code | 71–74 | On-board catering codes | no | 28,422 | 7 | `(blank)`×485297<br>`T␣␣␣`×14316<br>`F␣␣␣`×11792<br>`C␣␣␣`×1800<br>`R␣␣␣`×444<br>`M␣␣␣`×69<br>`FT␣␣`×1 |
| Service Branding | 75–78 | Retail branding codes | no | 47 | 3 | `(blank)`×513672<br>`U␣␣␣`×46<br>`E␣␣␣`×1 |
| Spare | 79–79 | Unused | no | 0 | 1 | `(blank)`×513719 |
| STP indicator | 80–80 | C/N/O/P short-term plan flag | yes — service_guid suffix; default P | 513,719 | 4 | `O`×151840<br>`N`×142327<br>`P`×129424<br>`C`×90128 |

### `BS` value detail

#### Record Identity (cols 1–2) — parser: **yes**

Parser note: Starts a new schedule draft

- `BS` × 513,719 — see field meaning

#### Transaction Type (cols 3–3) — parser: **no**

Parser note: Full MCA is effectively all New

- `N` × 513,719 — New

#### Train UID (cols 4–9) — parser: **yes**

Parser note: service_guid / journey key

- `…(additional␣distinct␣values␣truncated)` × 500,831 — identifier literal
- `G01701` × 13 — identifier literal
- `G01706` × 13 — identifier literal
- `G01702` × 12 — identifier literal
- `G01704` × 12 — identifier literal
- `G01705` × 12 — identifier literal
- `G01703` × 11 — identifier literal
- `C15091` × 9 — identifier literal
- `C15094` × 9 — identifier literal
- `C15095` × 9 — identifier literal
- `C15013` × 8 — identifier literal
- `C15016` × 8 — identifier literal
- `C15017` × 7 — identifier literal
- `C15082` × 7 — identifier literal
- `C15090` × 7 — identifier literal
- `C00045` × 6 — identifier literal
- `C00046` × 6 — identifier literal
- `C00047` × 6 — identifier literal
- `C00048` × 6 — identifier literal
- `C00049` × 6 — identifier literal
- `C00050` × 6 — identifier literal
- `C00122` × 6 — identifier literal
- `C00163` × 6 — identifier literal
- `C00573` × 6 — identifier literal
- `C00671` × 6 — identifier literal
- `C01221` × 6 — identifier literal
- `C01222` × 6 — identifier literal
- `C01226` × 6 — identifier literal
- `C01227` × 6 — identifier literal
- `C01228` × 6 — identifier literal
- `C01232` × 6 — identifier literal
- `C01234` × 6 — identifier literal
- `C02119` × 6 — identifier literal
- `C02537` × 6 — identifier literal
- `C02538` × 6 — identifier literal
- `C02539` × 6 — identifier literal
- `C02540` × 6 — identifier literal
- `C02541` × 6 — identifier literal
- `C02544` × 6 — identifier literal
- `C02545` × 6 — identifier literal
- … and **4,961** more distinct values

#### Date Runs From (cols 10–15) — parser: **yes**

Parser note: runDate / date_runs_from

- `261214` × 25,303 — see field meaning
- `261219` × 23,853 — see field meaning
- `261213` × 21,967 — see field meaning
- `261228` × 21,805 — see field meaning
- `260518` × 20,225 — see field meaning
- `261226` × 20,009 — see field meaning
- `260523` × 16,435 — see field meaning
- `261225` × 14,496 — see field meaning
- `260517` × 12,682 — see field meaning
- `270116` × 12,412 — see field meaning
- `270123` × 12,288 — see field meaning
- `270124` × 12,036 — see field meaning
- `270117` × 11,270 — see field meaning
- `261224` × 11,023 — see field meaning
- `270110` × 10,619 — see field meaning
- `261128` × 10,333 — see field meaning
- `261227` × 10,098 — see field meaning
- `261115` × 10,073 — see field meaning
- `261129` × 9,999 — see field meaning
- `261221` × 9,816 — see field meaning
- `270101` × 9,053 — see field meaning
- `270131` × 8,671 — see field meaning
- `270102` × 8,399 — see field meaning
- `261122` × 8,163 — see field meaning
- `270221` × 7,853 — see field meaning
- `261108` × 7,564 — see field meaning
- `270130` × 7,368 — see field meaning
- `270214` × 7,263 — see field meaning
- `261114` × 7,253 — see field meaning
- `270103` × 7,089 — see field meaning
- `261206` × 6,937 — see field meaning
- `261107` × 6,900 — see field meaning
- `261121` × 6,151 — see field meaning
- `270109` × 6,077 — see field meaning
- `270220` × 6,044 — see field meaning
- `270207` × 5,486 — see field meaning
- `261205` × 5,287 — see field meaning
- `261220` × 4,586 — see field meaning
- `261229` × 4,482 — see field meaning
- `261231` × 4,329 — see field meaning
- … and **216** more distinct values

#### Date Runs To (cols 16–21) — parser: **yes**

Parser note: date_runs_to

- `270101` × 26,418 — see field meaning
- `261212` × 25,879 — see field meaning
- `261211` × 23,017 — see field meaning
- `270515` × 22,940 — see field meaning
- `261206` × 22,695 — see field meaning
- `270514` × 21,347 — see field meaning
- `261226` × 19,671 — see field meaning
- `270509` × 14,930 — see field meaning
- `270123` × 13,008 — see field meaning
- `261225` × 12,872 — see field meaning
- `270124` × 12,446 — see field meaning
- `270116` × 11,880 — see field meaning
- `270102` × 11,056 — see field meaning
- `261231` × 10,806 — see field meaning
- `270117` × 10,594 — see field meaning
- `261115` × 10,061 — see field meaning
- `270110` × 9,999 — see field meaning
- `261128` × 9,949 — see field meaning
- `261224` × 9,785 — see field meaning
- `270131` × 9,710 — see field meaning
- `261129` × 9,665 — see field meaning
- `261227` × 9,486 — see field meaning
- `270130` × 8,445 — see field meaning
- `270221` × 8,443 — see field meaning
- `261122` × 8,388 — see field meaning
- `261108` × 7,716 — see field meaning
- `270103` × 7,689 — see field meaning
- `270214` × 7,113 — see field meaning
- `261107` × 7,009 — see field meaning
- `261114` × 6,799 — see field meaning
- `261213` × 6,798 — see field meaning
- `261121` × 6,624 — see field meaning
- `270220` × 6,566 — see field meaning
- `261228` × 5,807 — see field meaning
- `261205` × 5,789 — see field meaning
- `270109` × 5,789 — see field meaning
- `270207` × 5,045 — see field meaning
- `261220` × 4,767 — see field meaning
- `270206` × 4,023 — see field meaning
- `261219` × 3,909 — see field meaning
- … and **111** more distinct values

#### Days Run (cols 22–28) — parser: **yes**

Parser note: days_run column

- `0000001` × 165,931 — runs S
- `0000010` × 163,384 — runs S
- `1111100` × 71,247 — runs MTWTF
- `0000100` × 29,448 — runs F
- `1111000` × 14,727 — runs MTWT
- `1000000` × 12,729 — runs M
- `0001000` × 12,094 — runs T
- `1111110` × 7,322 — runs MTWTFS
- `0001100` × 6,365 — runs TF
- `1110000` × 4,828 — runs MTW
- `1100000` × 3,802 — runs MT
- `0111100` × 3,531 — runs TWTF
- `0100000` × 3,435 — runs T
- `0111000` × 3,289 — runs TWT
- `0010000` × 3,266 — runs W
- `0000110` × 2,349 — runs FS
- `0011100` × 840 — runs WTF
- `0011000` × 802 — runs WT
- `0111110` × 745 — runs TWTFS
- `0110000` × 725 — runs TW
- `1000100` × 411 — runs MF
- `1111010` × 302 — runs MTWTS
- `1100100` × 273 — runs MTF
- `0001110` × 260 — runs TFS
- `1110100` × 217 — runs MTWF
- `1011100` × 189 — runs MWTF
- `1011000` × 185 — runs MWT
- `1101100` × 150 — runs MTTF
- `0101100` × 142 — runs TTF
- `1001100` × 117 — runs MTF
- `0101000` × 117 — runs TT
- `1010000` × 104 — runs MW
- `1101000` × 88 — runs MTT
- `0110100` × 70 — runs TWF
- `1001000` × 63 — runs MT
- `0010100` × 45 — runs WF
- `0100100` × 33 — runs TF
- `1010100` × 29 — runs MWF
- `0111010` × 15 — runs TWTS
- `0010110` × 7 — runs WFS
- `1000010` × 7 — runs MS
- `1101110` × 7 — runs MTTFS
- `1100010` × 5 — runs MTS
- `1110110` × 4 — runs MTWFS
- `1110010` × 4 — runs MTWS
- `0110010` × 3 — runs TWS
- `0101110` × 2 — runs TTFS
- `1010110` × 2 — runs MWFS
- `0100010` × 2 — runs TS
- `0011110` × 2 — runs WTFS
- `0001010` × 2 — runs TS
- `0100110` × 1 — runs TFS
- `0110110` × 1 — runs TWFS
- `1000110` × 1 — runs MFS

#### Bank Holiday Running (cols 29–29) — parser: **no**

- `(blank)` × 512,406 — No special BH treatment (blank)
- `X` × 1,313 — Does not run on bank holidays

#### Train Status (cols 30–30) — parser: **no**

- `P` × 267,455 — Passenger (timetabled)
- `(blank)` × 90,128 — unlisted code in this sample
- `5` × 82,561 — Bus STP
- `1` × 59,792 — Passenger STP
- `B` × 12,663 — Bus (WTT)
- `S` × 1,120 — unlisted code in this sample

#### Train Category (cols 31–32) — parser: **no**

- `OO` × 192,722 — see field meaning
- `XX` × 127,452 — see field meaning
- `(blank)` × 91,248 — (blank / unused in this row)
- `BR` × 83,814 — see field meaning
- `BS` × 11,410 — see field meaning
- `OL` × 6,522 — see field meaning
- `XZ` × 549 — see field meaning
- `XC` × 2 — see field meaning

#### Train Identity (cols 33–36) — parser: **no**

- `0B00` × 95,224 — see field meaning
- `(blank)` × 90,128 — (blank / unused in this row)
- `0S00` × 1,120 — see field meaning
- `2J23` × 236 — see field meaning
- `2J22` × 232 — see field meaning
- `2J24` × 227 — see field meaning
- `2J26` × 224 — see field meaning
- `2K16` × 212 — see field meaning
- `1P46` × 212 — see field meaning
- `2J32` × 210 — see field meaning
- `2J21` × 208 — see field meaning
- `2J31` × 204 — see field meaning
- `2K12` × 202 — see field meaning
- `2J29` × 200 — see field meaning
- `2A24` × 199 — see field meaning
- `2K28` × 197 — see field meaning
- `1B43` × 194 — see field meaning
- `2I02` × 194 — see field meaning
- `2J25` × 193 — see field meaning
- `1B35` × 193 — see field meaning
- `2J27` × 189 — see field meaning
- `2J05` × 186 — see field meaning
- `2J28` × 186 — see field meaning
- `2J04` × 182 — see field meaning
- `2C30` × 181 — see field meaning
- `2J11` × 180 — see field meaning
- `2N50` × 180 — see field meaning
- `2I04` × 179 — see field meaning
- `2J33` × 177 — see field meaning
- `2N14` × 177 — see field meaning
- `1B52` × 177 — see field meaning
- `2K32` × 176 — see field meaning
- `2J40` × 176 — see field meaning
- `2A32` × 175 — see field meaning
- `2A22` × 174 — see field meaning
- `2K24` × 173 — see field meaning
- `2C66` × 173 — see field meaning
- `2K36` × 173 — see field meaning
- `2C34` × 172 — see field meaning
- `1B46` × 171 — see field meaning
- … and **6,686** more distinct values

#### Headcode (cols 37–40) — parser: **no**

- `(blank)` × 361,724 — (blank / unused in this row)
- `RA1␣` × 1,843 — see field meaning
- `0202` × 1,094 — see field meaning
- `0101` × 940 — see field meaning
- `28␣␣` × 400 — see field meaning
- `801␣` × 383 — see field meaning
- `34␣␣` × 365 — see field meaning
- `A3␣␣` × 354 — see field meaning
- `0200` × 342 — see field meaning
- `0100` × 328 — see field meaning
- `57␣␣` × 312 — see field meaning
- `164␣` × 302 — see field meaning
- `118␣` × 268 — see field meaning
- `310␣` × 230 — see field meaning
- `301␣` × 217 — see field meaning
- `6␣␣␣` × 137 — see field meaning
- `1001` × 121 — see field meaning
- `1002` × 115 — see field meaning
- `1004` × 111 — see field meaning
- `6076` × 110 — see field meaning
- `6040` × 110 — see field meaning
- `6020` × 105 — see field meaning
- `6060` × 105 — see field meaning
- `5301` × 103 — see field meaning
- `3001` × 101 — see field meaning
- `5001` × 101 — see field meaning
- `1000` × 100 — see field meaning
- `1120` × 100 — see field meaning
- `1005` × 99 — see field meaning
- `5020` × 97 — see field meaning
- `5072` × 97 — see field meaning
- `1201` × 96 — see field meaning
- `1116` × 96 — see field meaning
- `5060` × 95 — see field meaning
- `1218` × 94 — see field meaning
- `3101` × 92 — see field meaning
- `2101` × 92 — see field meaning
- `5028` × 92 — see field meaning
- `3021` × 91 — see field meaning
- `6016` × 91 — see field meaning
- … and **8,339** more distinct values

#### Course Indicator (cols 41–41) — parser: **no**

- `1` × 513,719 — see field meaning

#### Train Service Code (cols 42–49) — parser: **no**

- `(blank)` × 90,128 — (blank / unused in this row)
- `21381001` × 8,420 — see field meaning
- `24744000` × 7,017 — see field meaning
- `21939001` × 6,376 — see field meaning
- `21734000` × 6,305 — see field meaning
- `24743000` × 5,399 — see field meaning
- `24747000` × 5,279 — see field meaning
- `25527005` × 5,000 — see field meaning
- `24604004` × 4,873 — see field meaning
- `24746000` × 4,689 — see field meaning
- `21943001` × 4,622 — see field meaning
- `24748000` × 4,505 — see field meaning
- `22214000` × 4,407 — see field meaning
- `24620204` × 4,385 — see field meaning
- `21726000` × 4,093 — see field meaning
- `24655005` × 4,060 — see field meaning
- `24680004` × 3,954 — see field meaning
- `24657005` × 3,839 — see field meaning
- `24782000` × 3,828 — see field meaning
- `24745000` × 3,804 — see field meaning
- `25434000` × 3,742 — see field meaning
- `24605004` × 3,701 — see field meaning
- `21381901` × 3,578 — see field meaning
- `12302012` × 3,537 — see field meaning
- `21936004` × 3,491 — see field meaning
- `24623104` × 3,467 — see field meaning
- `22209000` × 3,215 — see field meaning
- `21727000` × 3,204 — see field meaning
- `23563015` × 3,154 — see field meaning
- `24682004` × 3,148 — see field meaning
- `13560015` × 3,145 — see field meaning
- `24673605` × 3,013 — see field meaning
- `22728000` × 2,961 — see field meaning
- `21382001` × 2,907 — see field meaning
- `24602004` × 2,879 — see field meaning
- `22215003` × 2,854 — see field meaning
- `21724000` × 2,828 — see field meaning
- `24621104` × 2,825 — see field meaning
- `25370002` × 2,812 — see field meaning
- `21911000` × 2,807 — see field meaning
- … and **389** more distinct values

#### Business Sector (cols 50–50) — parser: **no**

- `(blank)` × 491,244 — (blank / unused in this row)
- `Z` × 10,852 — see field meaning
- `1` × 6,221 — see field meaning
- `2` × 5,306 — see field meaning
- `4` × 76 — see field meaning
- `0` × 20 — see field meaning

#### Power Type (cols 51–53) — parser: **no**

- `EMU` × 236,030 — see field meaning
- `(blank)` × 186,472 — (blank / unused in this row)
- `DMU` × 88,764 — see field meaning
- `D␣␣` × 1,310 — see field meaning
- `E␣␣` × 1,143 — see field meaning

#### Timing Load (cols 54–57) — parser: **no**

- `(blank)` × 314,677 — (blank / unused in this row)
- `S␣␣␣` × 26,107 — see field meaning
- `E␣␣␣` × 18,335 — see field meaning
- `700␣` × 15,935 — see field meaning
- `345␣` × 13,154 — see field meaning
- `720␣` × 12,068 — see field meaning
- `378␣` × 10,988 — see field meaning
- `387␣` × 8,877 — see field meaning
- `710␣` × 8,640 — see field meaning
- `802␣` × 8,141 — see field meaning
- `506␣` × 7,019 — see field meaning
- `800␣` × 6,415 — see field meaning
- `357␣` × 6,108 — see field meaning
- `197␣` × 5,161 — see field meaning
- `390␣` × 5,026 — see field meaning
- `T␣␣␣` × 4,814 — see field meaning
- `745␣` × 3,838 — see field meaning
- `N␣␣␣` × 3,489 — see field meaning
- `385␣` × 3,469 — see field meaning
- `X␣␣␣` × 3,401 — see field meaning
- `323␣` × 3,059 — see field meaning
- `755␣` × 3,046 — see field meaning
- `395␣` × 2,594 — see field meaning
- `V␣␣␣` × 2,519 — see field meaning
- `717␣` × 2,489 — see field meaning
- `196␣` × 2,030 — see field meaning
- `730␣` × 1,376 — see field meaning
- `333␣` × 1,343 — see field meaning
- `360␣` × 1,216 — see field meaning
- `69␣␣` × 1,095 — see field meaning
- `810␣` × 1,085 — see field meaning
- `0␣␣␣` × 988 — see field meaning
- `777␣` × 759 — see field meaning
- `484␣` × 756 — see field meaning
- `331␣` × 631 — see field meaning
- `324␣` × 508 — see field meaning
- `397␣` × 469 — see field meaning
- `805␣` × 373 — see field meaning
- `231␣` × 359 — see field meaning
- `245␣` × 335 — see field meaning
- `330␣` × 316 — see field meaning
- `350␣` × 221 — see field meaning
- `92␣␣` × 196 — see field meaning
- `68␣␣` × 114 — see field meaning
- `319␣` × 103 — see field meaning
- `210␣` × 76 — see field meaning
- `398␣` × 1 — see field meaning

#### Speed (cols 58–60) — parser: **no**

- `(blank)` × 186,472 — (blank / unused in this row)
- `100` × 144,783 — see field meaning
- `075` × 94,442 — see field meaning
- `090` × 37,511 — see field meaning
- `125` × 26,545 — see field meaning
- `110` × 13,796 — see field meaning
- `045` × 6,174 — see field meaning
- `140` × 2,594 — see field meaning
- `050` × 1,204 — see field meaning
- `080` × 196 — see field meaning
- `186` × 1 — see field meaning
- `060` × 1 — see field meaning

#### Operating Chars (cols 61–66) — parser: **no**

- `(blank)` × 389,648 — (blank / unused in this row)
- `D␣␣␣␣␣` × 119,662 — see field meaning
- `G␣␣␣␣␣` × 3,578 — see field meaning
- `R␣␣␣␣␣` × 422 — see field meaning
- `EP␣␣␣␣` × 409 — see field meaning

#### Train Class (cols 67–67) — parser: **no**

- `S` × 226,070 — see field meaning
- `(blank)` × 198,492 — (blank / unused in this row)
- `B` × 89,157 — see field meaning

#### Sleepers (cols 68–68) — parser: **no**

- `(blank)` × 513,170 — (blank / unused in this row)
- `B` × 422 — see field meaning
- `S` × 127 — see field meaning

#### Reservations (cols 69–69) — parser: **no**

- `(blank)` × 342,797 — None / blank
- `S` × 140,747 — Seat reservations possible from any station
- `A` × 18,448 — Seat reservations compulsory
- `R` × 11,727 — Seat reservations recommended

#### Connect Indicator (cols 70–70) — parser: **no**

- `(blank)` × 513,719 — (blank / unused in this row)

#### Catering Code (cols 71–74) — parser: **no**

- `(blank)` × 485,297 — (blank / unused in this row)
- `T␣␣␣` × 14,316 — see field meaning
- `F␣␣␣` × 11,792 — see field meaning
- `C␣␣␣` × 1,800 — see field meaning
- `R␣␣␣` × 444 — see field meaning
- `M␣␣␣` × 69 — see field meaning
- `FT␣␣` × 1 — see field meaning

#### Service Branding (cols 75–78) — parser: **no**

- `(blank)` × 513,672 — (blank / unused in this row)
- `U␣␣␣` × 46 — see field meaning
- `E␣␣␣` × 1 — see field meaning

#### STP indicator (cols 80–80) — parser: **yes**

Parser note: service_guid suffix; default P

- `O` × 151,840 — STP overlay of permanent schedule
- `N` × 142,327 — New STP schedule
- `P` × 129,424 — Permanent
- `C` × 90,128 — STP cancellation of permanent schedule

## `BX` — Basic Schedule Extra Details (423,591 rows)

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant BX | yes | 423,591 | 1 | `BX`×423591 |
| Traction Class | 3–6 | Not used — always blank | no | 0 | 1 | `(blank)`×423591 |
| UIC Code | 7–11 | Channel Tunnel Europe trains only | no | 0 | 1 | `(blank)`×423591 |
| ATOC Code | 12–13 | TOC code (e.g. LM, VT, GW) | yes — LM filter gate | 423,591 | 33 | `SW`×47146<br>`SN`×45279<br>`SE`×37124<br>`GW`×31740<br>`AW`×25769<br>`LE`×23732<br>`NT`×22674<br>`LO`×20692<br>… |
| Applicable Timetable Code | 14–14 | Always Y in this feed | no | 423,591 | 1 | `Y`×423591 |
| Retail Service ID | 15–22 | Retail / RSID | no | 420,927 | 120321 | `(blank)`×2664<br>`HX020200`×1080<br>`HX010100`×911<br>`HX020000`×340<br>`HX010000`×319<br>`TP527900`×72<br>`TP530100`×72<br>`TP566100`×69<br>… |
| Source | 23–23 | Not used — always blank | no | 0 | 1 | `(blank)`×423591 |
| Spare | 24–80 | Unused | no | 0 | 1 | `(blank)`×423591 |

### `BX` value detail

#### Record Identity (cols 1–2) — parser: **yes**

- `BX` × 423,591 — see field meaning

#### Traction Class (cols 3–6) — parser: **no**

- `(blank)` × 423,591 — (blank / unused in this row)

#### UIC Code (cols 7–11) — parser: **no**

- `(blank)` × 423,591 — (blank / unused in this row)

#### ATOC Code (cols 12–13) — parser: **yes**

Parser note: LM filter gate

- `SW` × 47,146 — Train Operating Company code
- `SN` × 45,279 — Train Operating Company code
- `SE` × 37,124 — Train Operating Company code
- `GW` × 31,740 — Train Operating Company code
- `AW` × 25,769 — Train Operating Company code
- `LE` × 23,732 — Train Operating Company code
- `NT` × 22,674 — Train Operating Company code
- `LO` × 20,692 — Train Operating Company code
- `SR` × 19,980 — Train Operating Company code
- `XR` × 19,345 — Train Operating Company code
- `TL` × 17,121 — Train Operating Company code
- `LM` × 15,910 — Train Operating Company code
- `GN` × 15,208 — Train Operating Company code
- `TP` × 13,817 — Train Operating Company code
- `ME` × 10,251 — Train Operating Company code
- `VT` × 9,521 — Train Operating Company code
- `EM` × 9,204 — Train Operating Company code
- `CC` × 7,335 — Train Operating Company code
- `LT` × 7,102 — Train Operating Company code
- `XC` × 5,558 — Train Operating Company code
- `CH` × 5,046 — Train Operating Company code
- `GR` × 4,414 — Train Operating Company code
- `HX` × 2,713 — Train Operating Company code
- `GX` × 2,290 — Train Operating Company code
- `IL` × 2,056 — Train Operating Company code
- `TW` × 1,108 — Train Operating Company code
- `CS` × 437 — Train Operating Company code
- `GC` × 245 — Train Operating Company code
- `LF` × 237 — Train Operating Company code
- `LD` × 186 — Train Operating Company code
- `QC` × 178 — Train Operating Company code
- `HT` × 172 — Train Operating Company code
- `ES` × 1 — Train Operating Company code

#### Applicable Timetable Code (cols 14–14) — parser: **no**

- `Y` × 423,591 — Subject to Applicable Timetable (always Y in feed)

#### Retail Service ID (cols 15–22) — parser: **no**

- `(blank)` × 2,664 — (blank / unused in this row)
- `HX020200` × 1,080 — see field meaning
- `HX010100` × 911 — see field meaning
- `HX020000` × 340 — see field meaning
- `HX010000` × 319 — see field meaning
- `TP527900` × 72 — see field meaning
- `TP530100` × 72 — see field meaning
- `TP566100` × 69 — see field meaning
- `TP507600` × 63 — see field meaning
- `TP506900` × 58 — see field meaning
- `TP516600` × 56 — see field meaning
- `TP516800` × 56 — see field meaning
- `TP506800` × 55 — see field meaning
- `TP530500` × 55 — see field meaning
- `TP607600` × 53 — see field meaning
- `TP530200` × 53 — see field meaning
- `TP530000` × 53 — see field meaning
- `GW121800` × 52 — see field meaning
- `TP517600` × 50 — see field meaning
- `LM600500` × 49 — see field meaning
- `SE507200` × 48 — see field meaning
- `TP546900` × 47 — see field meaning
- `GW447000` × 46 — see field meaning
- `TP520600` × 46 — see field meaning
- `AW302201` × 46 — see field meaning
- `SW127500` × 46 — see field meaning
- `TP507200` × 45 — see field meaning
- `TP526900` × 45 — see field meaning
- `TP500100` × 45 — see field meaning
- `LE081900` × 45 — see field meaning
- `VT548000` × 45 — see field meaning
- `GW111600` × 45 — see field meaning
- `SW148000` × 45 — see field meaning
- `TP516100` × 44 — see field meaning
- `TP508000` × 44 — see field meaning
- `TP524000` × 44 — see field meaning
- `SW146500` × 44 — see field meaning
- `GW447200` × 44 — see field meaning
- `GW737300` × 44 — see field meaning
- `GW747600` × 44 — see field meaning
- … and **120,281** more distinct values

#### Source (cols 23–23) — parser: **no**

- `(blank)` × 423,591 — (blank / unused in this row)

## `LO` — Origin Location (423,591 rows)

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant LO | yes | 423,591 | 1 | `LO`×423591 |
| Location | 3–10 | TIPLOC (7) + location suffix (8th char, usually blank) | partial — Parser reads TIPLOC only (cols 3–9); suffix ignored | 423,591 | 918 | _place names (TIPLOC codes)_ (not listed)<br>918 distinct; 0 blank |
| Scheduled Departure Time | 11–15 | Working WTT departure (HHMM + optional H half-min) | partial — Fallback when public departure is blank/0000 | 423,591 | 2465 | _train times_ (not listed)<br>2,465 distinct; 0 blank |
| Public Departure Time | 16–19 | Advertised departure HHMM; 0000 = none | yes — originStd / publicDep | 423,591 | 1435 | _train times_ (not listed)<br>1,435 distinct; 0 blank |
| Platform | 20–22 | Planned platform | no | 304,269 | 141 | `(blank)`×119322<br>`1␣␣`×62763<br>`2␣␣`×56746<br>`3␣␣`×43409<br>`4␣␣`×27279<br>`5␣␣`×19380<br>`6␣␣`×13127<br>`7␣␣`×7998<br>… |
| Line | 23–25 | Departure line / track code | no | 231,904 | 160 | `(blank)`×191687<br>`BUS`×83622<br>`SL␣`×15186<br>`FL␣`×13794<br>`DBF`×5663<br>`DFL`×5309<br>`UML`×5167<br>`EL␣`×4689<br>… |
| Engineering Allowance | 26–27 | Minutes engineering allowance | no | 3,798 | 19 | `(blank)`×419793<br>`5␣`×1822<br>`9␣`×622<br>`1␣`×567<br>`4␣`×245<br>`2␣`×159<br>`3␣`×156<br>`7␣`×53<br>… |
| Pathing Allowance | 28–29 | Minutes pathing allowance | no | 12,096 | 23 | `(blank)`×411495<br>`␣H`×7021<br>`1␣`×2320<br>`2␣`×612<br>`1H`×470<br>`5␣`×258<br>`6␣`×257<br>`3␣`×237<br>… |
| Activity | 30–41 | Up to 6×2-char activity codes; first is TB | no — Parser hardcodes activity='origin' | 423,591 | 20 | `TB␣␣␣␣␣␣␣␣␣␣`×421809<br>`TBN␣␣␣␣␣␣␣␣␣`×425<br>`TBX␣␣␣␣␣␣␣␣␣`×330<br>`TB-U␣␣␣␣␣␣␣␣`×288<br>`TBRM␣␣␣␣␣␣␣␣`×258<br>`TBK␣␣␣␣␣␣␣␣␣`×252<br>`TB-D␣␣␣␣␣␣␣␣`×158<br>`TBT␣␣␣␣␣␣␣␣␣`×31<br>… |
| Performance Allowance | 42–43 | Minutes performance allowance | no | 5,480 | 17 | `(blank)`×418111<br>`␣H`×2802<br>`1␣`×2288<br>`4␣`×125<br>`1H`×95<br>`5␣`×59<br>`2␣`×33<br>`7␣`×30<br>… |
| Spare | 44–80 | Unused | no | 0 | 1 | `(blank)`×423591 |

### `LO` value detail

#### Record Identity (cols 1–2) — parser: **yes**

- `LO` × 423,591 — see field meaning

#### Location (cols 3–10) — parser: **partial**

Parser note: Parser reads TIPLOC only (cols 3–9); suffix ignored

- _place names (TIPLOC codes)_ — literals not listed
- Distinct: **918**; non-blank rows: **423,591**; blank: **0**

#### Scheduled Departure Time (cols 11–15) — parser: **partial**

Parser note: Fallback when public departure is blank/0000

- _train times_ — literals not listed
- Distinct: **2,465**; non-blank rows: **423,591**; blank: **0**

#### Public Departure Time (cols 16–19) — parser: **yes**

Parser note: originStd / publicDep

- _train times_ — literals not listed
- Distinct: **1,435**; non-blank rows: **423,591**; blank: **0**

#### Platform (cols 20–22) — parser: **no**

- `(blank)` × 119,322 — (blank / unused in this row)
- `1␣␣` × 62,763 — see field meaning
- `2␣␣` × 56,746 — see field meaning
- `3␣␣` × 43,409 — see field meaning
- `4␣␣` × 27,279 — see field meaning
- `5␣␣` × 19,380 — see field meaning
- `6␣␣` × 13,127 — see field meaning
- `7␣␣` × 7,998 — see field meaning
- `8␣␣` × 6,582 — see field meaning
- `11␣` × 6,321 — see field meaning
- `9␣␣` × 5,753 — see field meaning
- `10␣` × 4,784 — see field meaning
- `12␣` × 4,349 — see field meaning
- `14␣` × 4,280 — see field meaning
- `13␣` × 4,161 — see field meaning
- `15␣` × 3,596 — see field meaning
- `0␣␣` × 2,798 — see field meaning
- `A␣␣` × 2,307 — see field meaning
- `16␣` × 2,222 — see field meaning
- `17␣` × 2,090 — see field meaning
- `3A␣` × 1,710 — see field meaning
- `18␣` × 1,329 — see field meaning
- `1A␣` × 1,291 — see field meaning
- `19␣` × 1,288 — see field meaning
- `BAY` × 1,147 — see field meaning
- `3B␣` × 1,101 — see field meaning
- `4A␣` × 1,023 — see field meaning
- `2A␣` × 890 — see field meaning
- `DPL` × 887 — see field meaning
- `4B␣` × 792 — see field meaning
- `7B␣` × 766 — see field meaning
- `7A␣` × 667 — see field meaning
- `1B␣` × 617 — see field meaning
- `5B␣` × 604 — see field meaning
- `24␣` × 570 — see field meaning
- `21␣` × 537 — see field meaning
- `13B` × 527 — see field meaning
- `4C␣` × 515 — see field meaning
- `2B␣` × 480 — see field meaning
- `D␣␣` × 413 — see field meaning
- … and **101** more distinct values

#### Line (cols 23–25) — parser: **no**

- `(blank)` × 191,687 — (blank / unused in this row)
- `BUS` × 83,622 — see field meaning
- `SL␣` × 15,186 — see field meaning
- `FL␣` × 13,794 — see field meaning
- `DBF` × 5,663 — see field meaning
- `DFL` × 5,309 — see field meaning
- `UML` × 5,167 — see field meaning
- `EL␣` × 4,689 — see field meaning
- `S␣␣` × 4,061 — see field meaning
- `D␣␣` × 3,818 — see field meaning
- `MFL` × 3,676 — see field meaning
- `DSL` × 3,583 — see field meaning
- `B␣␣` × 3,384 — see field meaning
- `MSL` × 3,377 — see field meaning
- `DC␣` × 3,194 — see field meaning
- `C␣␣` × 3,063 — see field meaning
- `USL` × 2,856 — see field meaning
- `DW␣` × 2,664 — see field meaning
- `DBS` × 2,606 — see field meaning
- `E␣␣` × 2,549 — see field meaning
- `RL␣` × 2,543 — see field meaning
- `X␣␣` × 2,513 — see field meaning
- `2␣␣` × 2,469 — see field meaning
- `UM␣` × 2,459 — see field meaning
- `9␣␣` × 2,397 — see field meaning
- `W␣␣` × 2,279 — see field meaning
- `URL` × 2,266 — see field meaning
- `ML␣` × 2,145 — see field meaning
- `WR1` × 1,951 — see field meaning
- `WL␣` × 1,849 — see field meaning
- `NLL` × 1,695 — see field meaning
- `F␣␣` × 1,639 — see field meaning
- `ADN` × 1,622 — see field meaning
- `3␣␣` × 1,431 — see field meaning
- `DLC` × 1,382 — see field meaning
- `1␣␣` × 1,359 — see field meaning
- `UEG` × 1,343 — see field meaning
- `PRL` × 1,178 — see field meaning
- `A1␣` × 1,127 — see field meaning
- `LSL` × 1,075 — see field meaning
- … and **120** more distinct values

#### Engineering Allowance (cols 26–27) — parser: **no**

- `(blank)` × 419,793 — (blank / unused in this row)
- `5␣` × 1,822 — see field meaning
- `9␣` × 622 — see field meaning
- `1␣` × 567 — see field meaning
- `4␣` × 245 — see field meaning
- `2␣` × 159 — see field meaning
- `3␣` × 156 — see field meaning
- `7␣` × 53 — see field meaning
- `8H` × 46 — see field meaning
- `␣H` × 37 — see field meaning
- `8␣` × 33 — see field meaning
- `10` × 28 — see field meaning
- `2H` × 14 — see field meaning
- `1H` × 7 — see field meaning
- `3H` × 3 — see field meaning
- `9H` × 2 — see field meaning
- `4H` × 2 — see field meaning
- `15` × 1 — see field meaning
- `5H` × 1 — see field meaning

#### Pathing Allowance (cols 28–29) — parser: **no**

- `(blank)` × 411,495 — (blank / unused in this row)
- `␣H` × 7,021 — see field meaning
- `1␣` × 2,320 — see field meaning
- `2␣` × 612 — see field meaning
- `1H` × 470 — see field meaning
- `5␣` × 258 — see field meaning
- `6␣` × 257 — see field meaning
- `3␣` × 237 — see field meaning
- `2H` × 209 — see field meaning
- `4␣` × 203 — see field meaning
- `8␣` × 185 — see field meaning
- `4H` × 126 — see field meaning
- `3H` × 51 — see field meaning
- `5H` × 48 — see field meaning
- `7␣` × 42 — see field meaning
- `9␣` × 20 — see field meaning
- `6H` × 17 — see field meaning
- `7H` × 5 — see field meaning
- `8H` × 4 — see field meaning
- `9H` × 4 — see field meaning
- `15` × 3 — see field meaning
- `12` × 2 — see field meaning
- `16` × 2 — see field meaning

#### Activity (cols 30–41) — parser: **no**

Parser note: Parser hardcodes activity='origin'

- `TB␣␣␣␣␣␣␣␣␣␣` × 421,809 — TB=Train begins
- `TBN␣␣␣␣␣␣␣␣␣` × 425 — TB=Train begins; N=Stops for other than passenger reasons
- `TBX␣␣␣␣␣␣␣␣␣` × 330 — TB=Train begins; X=Passes another train at this location
- `TB-U␣␣␣␣␣␣␣␣` × 288 — TB=Train begins; -U=Stops to attach vehicles
- `TBRM␣␣␣␣␣␣␣␣` × 258 — TB=Train begins; RM=?
- `TBK␣␣␣␣␣␣␣␣␣` × 252 — TB=Train begins; K=Passenger count point
- `TB-D␣␣␣␣␣␣␣␣` × 158 — TB=Train begins; -D=Stops to detach vehicles
- `TBT␣␣␣␣␣␣␣␣␣` × 31 — TB=Train begins; T=Stops to take up and set down passengers
- `TBC␣␣␣␣␣␣␣␣␣` × 7 — TB=Train begins; C=?
- `TBRM-U␣␣␣␣␣␣` × 6 — TB=Train begins; RM=?; -U=Stops to attach vehicles
- `TB-URM␣␣␣␣␣␣` × 5 — TB=Train begins; -U=Stops to attach vehicles; RM=?
- `TBK␣KE␣␣␣␣␣␣` × 4 — TB=Train begins; K=Passenger count point; KE=?
- `TBT␣RM␣␣␣␣␣␣` × 4 — TB=Train begins; T=Stops to take up and set down passengers; RM=?
- `TBT␣-DX␣␣␣␣␣` × 4 — TB=Train begins; T=Stops to take up and set down passengers; -D=Stops to detach vehicles; X=Passes another train at this location
- `TBRM-D␣␣␣␣␣␣` × 3 — TB=Train begins; RM=?; -D=Stops to detach vehicles
- `TBT␣-D␣␣␣␣␣␣` × 2 — TB=Train begins; T=Stops to take up and set down passengers; -D=Stops to detach vehicles
- `TBT␣-U␣␣␣␣␣␣` × 2 — TB=Train begins; T=Stops to take up and set down passengers; -U=Stops to attach vehicles
- `TBOPA␣␣␣␣␣␣␣` × 1 — TB=Train begins; OP=?; A=Stops for examination purposes
- `TBU␣␣␣␣␣␣␣␣␣` × 1 — TB=Train begins; U=Stops to take up passengers only
- `TBK␣OR␣␣␣␣␣␣` × 1 — TB=Train begins; K=Passenger count point; OR=?

#### Performance Allowance (cols 42–43) — parser: **no**

- `(blank)` × 418,111 — (blank / unused in this row)
- `␣H` × 2,802 — see field meaning
- `1␣` × 2,288 — see field meaning
- `4␣` × 125 — see field meaning
- `1H` × 95 — see field meaning
- `5␣` × 59 — see field meaning
- `2␣` × 33 — see field meaning
- `7␣` × 30 — see field meaning
- `3␣` × 17 — see field meaning
- `4H` × 7 — see field meaning
- `2H` × 4 — see field meaning
- `8␣` × 4 — see field meaning
- `9H` × 4 — see field meaning
- `6␣` × 4 — see field meaning
- `5H` × 4 — see field meaning
- `9␣` × 3 — see field meaning
- `6H` × 1 — see field meaning

## `CR` — Changes En Route (98,433 rows)

CR precedes the LI it modifies. Local parsers skip CR entirely.

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant CR | no — Entire record ignored | 98,433 | 1 | `CR`×98433 |
| Location | 3–10 | TIPLOC+suffix where change applies (precedes LI) | no | 98,433 | 258 | _place names (TIPLOC codes)_ (not listed)<br>258 distinct; 0 blank |
| Train Category | 11–12 | Category after change | no | 98,433 | 5 | `OO`×53407<br>`XX`×44821<br>`XZ`×181<br>`OL`×14<br>`BR`×10 |
| Train Identity | 13–16 | Reporting number after change | no | 98,433 | 5260 | `9T29`×156<br>`9T69`×154<br>`9T19`×150<br>`9T49`×144<br>`9T39`×139<br>`9T59`×137<br>`9U83`×133<br>`9H20`×130<br>… |
| Headcode | 17–20 | Headcode after change | no | 43,981 | 3725 | `(blank)`×54452<br>`4301`×135<br>`5166`×115<br>`5168`×111<br>`5161`×98<br>`5156`×91<br>`5157`×90<br>`5101`×90<br>… |
| Course Indicator | 21–21 | Course indicator | no | 98,433 | 1 | `1`×98433 |
| Train Service Code | 22–29 | Service code after change | no | 98,433 | 265 | `21381001`×6517<br>`21381901`×4066<br>`22218000`×2923<br>`21731000`×2551<br>`25375002`×2428<br>`22720000`×2330<br>`25370002`×2261<br>`22215003`×2208<br>… |
| Business Sector | 30–30 | Portion / sector | no | 4,867 | 4 | `(blank)`×93566<br>`1`×4213<br>`Z`×551<br>`2`×103 |
| Power Type | 31–33 | Power type after change | no | 98,423 | 6 | `EMU`×60636<br>`DMU`×37335<br>`E␣␣`×254<br>`D␣␣`×197<br>`(blank)`×10<br>`HST`×1 |
| Timing Load | 34–37 | Timing load after change | no | 84,422 | 40 | `(blank)`×14011<br>`345␣`×13146<br>`S␣␣␣`×11134<br>`802␣`×10790<br>`700␣`×10681<br>`378␣`×7666<br>`E␣␣␣`×4695<br>`197␣`×3505<br>… |
| Speed | 38–40 | Speed after change | no | 98,423 | 10 | `100`×30674<br>`075`×24789<br>`090`×19556<br>`125`×16548<br>`110`×3563<br>`140`×2143<br>`050`×1021<br>`080`×128<br>… |
| Operating Chars | 41–46 | Operating chars after change | no | 38,672 | 5 | `(blank)`×59761<br>`D␣␣␣␣␣`×38434<br>`R␣␣␣␣␣`×178<br>`EP␣␣␣␣`×45<br>`Q␣␣␣␣␣`×15 |
| Train Class | 47–47 | Class after change | no | 98,126 | 3 | `S`×68622<br>`B`×29504<br>`(blank)`×307 |
| Sleepers | 48–48 | Sleepers after change | no | 181 | 3 | `(blank)`×98252<br>`B`×178<br>`S`×3 |
| Reservations | 49–49 | Reservations after change | no | 51,594 | 4 | `(blank)`×46839<br>`S`×39064<br>`R`×9533<br>`A`×2997 |
| Connect Indicator | 50–50 | Connect indicator | no | 0 | 1 | `(blank)`×98433 |
| Catering Code | 51–54 | Catering after change | no | 16,172 | 7 | `(blank)`×82261<br>`T␣␣␣`×12590<br>`F␣␣␣`×3023<br>`C␣␣␣`×249<br>`R␣␣␣`×238<br>`M␣␣␣`×69<br>`TF␣␣`×3 |
| Service Branding | 55–58 | Branding after change | no | 24 | 2 | `(blank)`×98409<br>`U␣␣␣`×24 |
| Traction Class | 59–62 | Traction class | no | 0 | 1 | `(blank)`×98433 |
| UIC Code | 63–67 | UIC / Channel Tunnel | no | 0 | 1 | `(blank)`×98433 |
| Retail Service ID | 68–75 | Retail service id after change | no | 97,975 | 25667 | `(blank)`×458<br>`GW430100`×117<br>`TP516600`×115<br>`TP516800`×111<br>`TP510100`×90<br>`TP515600`×85<br>`TP516100`×75<br>`TP514900`×74<br>… |
| Spare | 76–80 | Unused | no | 0 | 1 | `(blank)`×98433 |

### `CR` value detail

#### Record Identity (cols 1–2) — parser: **no**

Parser note: Entire record ignored

- `CR` × 98,433 — see field meaning

#### Location (cols 3–10) — parser: **no**

- _place names (TIPLOC codes)_ — literals not listed
- Distinct: **258**; non-blank rows: **98,433**; blank: **0**

#### Train Category (cols 11–12) — parser: **no**

- `OO` × 53,407 — see field meaning
- `XX` × 44,821 — see field meaning
- `XZ` × 181 — see field meaning
- `OL` × 14 — see field meaning
- `BR` × 10 — see field meaning

#### Train Identity (cols 13–16) — parser: **no**

- `9T29` × 156 — see field meaning
- `9T69` × 154 — see field meaning
- `9T19` × 150 — see field meaning
- `9T49` × 144 — see field meaning
- `9T39` × 139 — see field meaning
- `9T59` × 137 — see field meaning
- `9U83` × 133 — see field meaning
- `9H20` × 130 — see field meaning
- `9T89` × 125 — see field meaning
- `1A40` × 123 — see field meaning
- `9U63` × 120 — see field meaning
- `9U13` × 119 — see field meaning
- `9U33` × 119 — see field meaning
- `9U73` × 119 — see field meaning
- `9U53` × 117 — see field meaning
- `1C00` × 117 — see field meaning
- `9U23` × 116 — see field meaning
- `1C38` × 116 — see field meaning
- `9W12` × 116 — see field meaning
- `9E20` × 115 — see field meaning
- `9H26` × 112 — see field meaning
- `9T79` × 110 — see field meaning
- `9H16` × 109 — see field meaning
- `9H36` × 109 — see field meaning
- `1B15` × 107 — see field meaning
- `9H10` × 107 — see field meaning
- `9U29` × 107 — see field meaning
- `9H70` × 106 — see field meaning
- `9U43` × 105 — see field meaning
- `9H30` × 104 — see field meaning
- `9H66` × 104 — see field meaning
- `9U49` × 104 — see field meaning
- `9W50` × 104 — see field meaning
- `9U19` × 103 — see field meaning
- `9U39` × 102 — see field meaning
- `2B26` × 101 — see field meaning
- `9W20` × 100 — see field meaning
- `9H40` × 100 — see field meaning
- `9U69` × 100 — see field meaning
- `9W60` × 98 — see field meaning
- … and **5,220** more distinct values

#### Headcode (cols 17–20) — parser: **no**

- `(blank)` × 54,452 — (blank / unused in this row)
- `4301` × 135 — see field meaning
- `5166` × 115 — see field meaning
- `5168` × 111 — see field meaning
- `5161` × 98 — see field meaning
- `5156` × 91 — see field meaning
- `5157` × 90 — see field meaning
- `5101` × 90 — see field meaning
- `5120` × 86 — see field meaning
- `2008` × 86 — see field meaning
- `5116` × 74 — see field meaning
- `5144` × 73 — see field meaning
- `5149` × 72 — see field meaning
- `5152` × 71 — see field meaning
- `5160` × 71 — see field meaning
- `5121` × 71 — see field meaning
- `5136` × 70 — see field meaning
- `5128` × 70 — see field meaning
- `5036` × 69 — see field meaning
- `2000` × 69 — see field meaning
- `4102` × 68 — see field meaning
- `5124` × 67 — see field meaning
- `5153` × 66 — see field meaning
- `5148` × 66 — see field meaning
- `5132` × 66 — see field meaning
- `5109` × 66 — see field meaning
- `5141` × 65 — see field meaning
- `2104` × 65 — see field meaning
- `5140` × 64 — see field meaning
- `2013` × 64 — see field meaning
- `5333` × 64 — see field meaning
- `5145` × 63 — see field meaning
- `5137` × 63 — see field meaning
- `2004` × 63 — see field meaning
- `2100` × 63 — see field meaning
- `2113` × 63 — see field meaning
- `5117` × 62 — see field meaning
- `5104` × 62 — see field meaning
- `5129` × 61 — see field meaning
- `5028` × 60 — see field meaning
- … and **3,685** more distinct values

#### Course Indicator (cols 21–21) — parser: **no**

- `1` × 98,433 — see field meaning

#### Train Service Code (cols 22–29) — parser: **no**

- `21381001` × 6,517 — see field meaning
- `21381901` × 4,066 — see field meaning
- `22218000` × 2,923 — see field meaning
- `21731000` × 2,551 — see field meaning
- `25375002` × 2,428 — see field meaning
- `22720000` × 2,330 — see field meaning
- `25370002` × 2,261 — see field meaning
- `22215003` × 2,208 — see field meaning
- `21381202` × 2,125 — see field meaning
- `22721000` × 1,973 — see field meaning
- `22728000` × 1,852 — see field meaning
- `24748000` × 1,590 — see field meaning
- `22729000` × 1,536 — see field meaning
- `25397003` × 1,440 — see field meaning
- `25392003` × 1,234 — see field meaning
- `22259000` × 1,221 — see field meaning
- `21936004` × 1,189 — see field meaning
- `22722000` × 1,144 — see field meaning
- `12303012` × 1,076 — see field meaning
- `22306003` × 1,055 — see field meaning
- `22209000` × 1,033 — see field meaning
- `22204000` × 1,026 — see field meaning
- `22214000` × 1,021 — see field meaning
- `25430000` × 991 — see field meaning
- `22261000` × 983 — see field meaning
- `12306212` × 943 — see field meaning
- `22340000` × 909 — see field meaning
- `21734000` × 875 — see field meaning
- `12332320` × 852 — see field meaning
- `25447000` × 847 — see field meaning
- `25507005` × 843 — see field meaning
- `25438000` × 825 — see field meaning
- `25442000` × 787 — see field meaning
- `21939001` × 775 — see field meaning
- `12304212` × 742 — see field meaning
- `22263110` × 732 — see field meaning
- `25440000` × 690 — see field meaning
- `25441001` × 686 — see field meaning
- `22761000` × 682 — see field meaning
- `12259320` × 681 — see field meaning
- … and **225** more distinct values

#### Business Sector (cols 30–30) — parser: **no**

- `(blank)` × 93,566 — (blank / unused in this row)
- `1` × 4,213 — see field meaning
- `Z` × 551 — see field meaning
- `2` × 103 — see field meaning

#### Power Type (cols 31–33) — parser: **no**

- `EMU` × 60,636 — see field meaning
- `DMU` × 37,335 — see field meaning
- `E␣␣` × 254 — see field meaning
- `D␣␣` × 197 — see field meaning
- `(blank)` × 10 — (blank / unused in this row)
- `HST` × 1 — see field meaning

#### Timing Load (cols 34–37) — parser: **no**

- `(blank)` × 14,011 — (blank / unused in this row)
- `345␣` × 13,146 — see field meaning
- `S␣␣␣` × 11,134 — see field meaning
- `802␣` × 10,790 — see field meaning
- `700␣` × 10,681 — see field meaning
- `378␣` × 7,666 — see field meaning
- `E␣␣␣` × 4,695 — see field meaning
- `197␣` × 3,505 — see field meaning
- `506␣` × 3,326 — see field meaning
- `800␣` × 2,487 — see field meaning
- `69␣␣` × 2,202 — see field meaning
- `V␣␣␣` × 2,145 — see field meaning
- `395␣` × 2,143 — see field meaning
- `755␣` × 1,349 — see field meaning
- `323␣` × 1,339 — see field meaning
- `730␣` × 1,248 — see field meaning
- `777␣` × 1,076 — see field meaning
- `810␣` × 1,028 — see field meaning
- `357␣` × 1,014 — see field meaning
- `720␣` × 896 — see field meaning
- `T␣␣␣` × 845 — see field meaning
- `805␣` × 275 — see field meaning
- `196␣` × 274 — see field meaning
- `710␣` × 192 — see field meaning
- `231␣` × 146 — see field meaning
- `92␣␣` × 128 — see field meaning
- `245␣` × 127 — see field meaning
- `387␣` × 110 — see field meaning
- `331␣` × 106 — see field meaning
- `319␣` × 102 — see field meaning
- `397␣` × 83 — see field meaning
- `X␣␣␣` × 51 — see field meaning
- `385␣` × 51 — see field meaning
- `330␣` × 20 — see field meaning
- `324␣` × 17 — see field meaning
- `390␣` × 11 — see field meaning
- `321␣` × 8 — see field meaning
- `N␣␣␣` × 3 — see field meaning
- `350␣` × 2 — see field meaning
- `455␣` × 1 — see field meaning

#### Speed (cols 38–40) — parser: **no**

- `100` × 30,674 — see field meaning
- `075` × 24,789 — see field meaning
- `090` × 19,556 — see field meaning
- `125` × 16,548 — see field meaning
- `110` × 3,563 — see field meaning
- `140` × 2,143 — see field meaning
- `050` × 1,021 — see field meaning
- `080` × 128 — see field meaning
- `(blank)` × 10 — (blank / unused in this row)
- `095` × 1 — see field meaning

#### Operating Chars (cols 41–46) — parser: **no**

- `(blank)` × 59,761 — (blank / unused in this row)
- `D␣␣␣␣␣` × 38,434 — see field meaning
- `R␣␣␣␣␣` × 178 — see field meaning
- `EP␣␣␣␣` × 45 — see field meaning
- `Q␣␣␣␣␣` × 15 — see field meaning

#### Train Class (cols 47–47) — parser: **no**

- `S` × 68,622 — see field meaning
- `B` × 29,504 — see field meaning
- `(blank)` × 307 — (blank / unused in this row)

#### Sleepers (cols 48–48) — parser: **no**

- `(blank)` × 98,252 — (blank / unused in this row)
- `B` × 178 — see field meaning
- `S` × 3 — see field meaning

#### Reservations (cols 49–49) — parser: **no**

- `(blank)` × 46,839 — (blank / unused in this row)
- `S` × 39,064 — see field meaning
- `R` × 9,533 — see field meaning
- `A` × 2,997 — see field meaning

#### Connect Indicator (cols 50–50) — parser: **no**

- `(blank)` × 98,433 — (blank / unused in this row)

#### Catering Code (cols 51–54) — parser: **no**

- `(blank)` × 82,261 — (blank / unused in this row)
- `T␣␣␣` × 12,590 — see field meaning
- `F␣␣␣` × 3,023 — see field meaning
- `C␣␣␣` × 249 — see field meaning
- `R␣␣␣` × 238 — see field meaning
- `M␣␣␣` × 69 — see field meaning
- `TF␣␣` × 3 — see field meaning

#### Service Branding (cols 55–58) — parser: **no**

- `(blank)` × 98,409 — (blank / unused in this row)
- `U␣␣␣` × 24 — see field meaning

#### Traction Class (cols 59–62) — parser: **no**

- `(blank)` × 98,433 — (blank / unused in this row)

#### UIC Code (cols 63–67) — parser: **no**

- `(blank)` × 98,433 — (blank / unused in this row)

#### Retail Service ID (cols 68–75) — parser: **no**

- `(blank)` × 458 — (blank / unused in this row)
- `GW430100` × 117 — see field meaning
- `TP516600` × 115 — see field meaning
- `TP516800` × 111 — see field meaning
- `TP510100` × 90 — see field meaning
- `TP515600` × 85 — see field meaning
- `TP516100` × 75 — see field meaning
- `TP514900` × 74 — see field meaning
- `TP514400` × 73 — see field meaning
- `TP512000` × 71 — see field meaning
- `TP515700` × 71 — see field meaning
- `TP516000` × 70 — see field meaning
- `TP512800` × 70 — see field meaning
- `TP513600` × 68 — see field meaning
- `TP513200` × 66 — see field meaning
- `TP512400` × 66 — see field meaning
- `TP515200` × 65 — see field meaning
- `TP514000` × 64 — see field meaning
- `TP514100` × 63 — see field meaning
- `TP514800` × 63 — see field meaning
- `TP513700` × 63 — see field meaning
- `TP511600` × 63 — see field meaning
- `AW533300` × 62 — see field meaning
- `TP512900` × 61 — see field meaning
- `TP514500` × 60 — see field meaning
- `NT410200` × 60 — see field meaning
- `TP512100` × 59 — see field meaning
- `TP515300` × 58 — see field meaning
- `GW636700` × 58 — see field meaning
- `AW201800` × 58 — see field meaning
- `TP512500` × 57 — see field meaning
- `TP511300` × 57 — see field meaning
- `TP510900` × 57 — see field meaning
- `TP510400` × 56 — see field meaning
- `TP511700` × 55 — see field meaning
- `TP513300` × 55 — see field meaning
- `GW873600` × 54 — see field meaning
- `TP505200` × 53 — see field meaning
- `TP503600` × 51 — see field meaning
- `TP517600` × 51 — see field meaning
- … and **25,627** more distinct values

## `LI` — Intermediate Location (6,932,028 rows)

mca_journeys.py keeps TIPLOC only for layout; cif.ts also keeps public times.

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant LI | yes | 6,932,028 | 1 | `LI`×6932028 |
| Location | 3–10 | TIPLOC + suffix | partial — TIPLOC only (cols 3–9) | 6,932,028 | 4021 | _place names (TIPLOC codes)_ (not listed)<br>4,021 distinct; 0 blank |
| Scheduled Arrival Time | 11–15 | Working arrival (or blank if pass) | partial — Fallback for public arrival | 3,645,320 | 2878 | _train times_ (not listed)<br>2,878 distinct; 3,286,708 blank |
| Scheduled Departure Time | 16–20 | Working departure (or blank if pass) | partial — Fallback for public departure | 3,645,320 | 2878 | _train times_ (not listed)<br>2,878 distinct; 3,286,708 blank |
| Scheduled Pass | 21–25 | Working pass time when not calling | partial — Used indirectly when public times absent (pass detection) | 3,286,708 | 2879 | _train times_ (not listed)<br>2,879 distinct; 3,645,320 blank |
| Public Arrival | 26–29 | Advertised arrival; 0000 = none | yes | 6,932,028 | 1440 | _train times_ (not listed)<br>1,440 distinct; 0 blank |
| Public Departure | 30–33 | Advertised departure; 0000 = none | yes | 6,932,028 | 1440 | _train times_ (not listed)<br>1,440 distinct; 0 blank |
| Platform | 34–36 | Planned platform | no | 2,712,996 | 138 | `(blank)`×4219032<br>`2␣␣`×875735<br>`1␣␣`×836826<br>`3␣␣`×335855<br>`4␣␣`×259268<br>`5␣␣`×74304<br>`A␣␣`×58092<br>`B␣␣`×56122<br>… |
| Line | 37–39 | Line code | no | 1,549,313 | 265 | `(blank)`×5382715<br>`FL␣`×491436<br>`SL␣`×220655<br>`ML␣`×137822<br>`RL␣`×72437<br>`BUS`×25871<br>`EL␣`×25470<br>`DML`×18180<br>… |
| Path | 40–42 | Path code | no | 397,986 | 72 | `(blank)`×6534042<br>`FL␣`×184673<br>`SL␣`×68438<br>`ML␣`×43380<br>`EL␣`×19619<br>`RL␣`×17110<br>`BUS`×13815<br>`S␣␣`×5380<br>… |
| Activity | 43–54 | Up to 6×2-char activity codes | partial — Not read; activity inferred as call vs pass from times | 3,656,354 | 104 | `T␣␣␣␣␣␣␣␣␣␣␣`×3522168<br>`(blank)`×3275674<br>`R␣␣␣␣␣␣␣␣␣␣␣`×22154<br>`D␣␣␣␣␣␣␣␣␣␣␣`×20266<br>`T␣RM␣␣␣␣␣␣␣␣`×18391<br>`T␣X␣␣␣␣␣␣␣␣␣`×16673<br>`X␣␣␣␣␣␣␣␣␣␣␣`×10992<br>`U␣␣␣␣␣␣␣␣␣␣␣`×10595<br>… |
| Engineering Allowance | 55–56 | Engineering allowance | no | 374,516 | 29 | `(blank)`×6557512<br>`1␣`×335941<br>`2␣`×18183<br>`5␣`×8930<br>`3␣`×2796<br>`␣H`×2178<br>`4␣`×1994<br>`1H`×1914<br>… |
| Pathing Allowance | 57–58 | Pathing allowance | no | 384,822 | 26 | `(blank)`×6547206<br>`␣H`×146585<br>`1␣`×112410<br>`1H`×41366<br>`2␣`×38074<br>`2H`×15028<br>`3␣`×13454<br>`3H`×5591<br>… |
| Performance Allowance | 59–60 | Performance allowance | no | 277,683 | 20 | `(blank)`×6654345<br>`1␣`×140687<br>`␣H`×114895<br>`1H`×11765<br>`2␣`×8599<br>`3␣`×715<br>`2H`×653<br>`4␣`×125<br>… |
| Spare | 61–80 | Unused | no | 0 | 1 | `(blank)`×6932028 |

### `LI` value detail

#### Record Identity (cols 1–2) — parser: **yes**

- `LI` × 6,932,028 — see field meaning

#### Location (cols 3–10) — parser: **partial**

Parser note: TIPLOC only (cols 3–9)

- _place names (TIPLOC codes)_ — literals not listed
- Distinct: **4,021**; non-blank rows: **6,932,028**; blank: **0**

#### Scheduled Arrival Time (cols 11–15) — parser: **partial**

Parser note: Fallback for public arrival

- _train times_ — literals not listed
- Distinct: **2,878**; non-blank rows: **3,645,320**; blank: **3,286,708**

#### Scheduled Departure Time (cols 16–20) — parser: **partial**

Parser note: Fallback for public departure

- _train times_ — literals not listed
- Distinct: **2,878**; non-blank rows: **3,645,320**; blank: **3,286,708**

#### Scheduled Pass (cols 21–25) — parser: **partial**

Parser note: Used indirectly when public times absent (pass detection)

- _train times_ — literals not listed
- Distinct: **2,879**; non-blank rows: **3,286,708**; blank: **3,645,320**

#### Public Arrival (cols 26–29) — parser: **yes**

- _train times_ — literals not listed
- Distinct: **1,440**; non-blank rows: **6,932,028**; blank: **0**

#### Public Departure (cols 30–33) — parser: **yes**

- _train times_ — literals not listed
- Distinct: **1,440**; non-blank rows: **6,932,028**; blank: **0**

#### Platform (cols 34–36) — parser: **no**

- `(blank)` × 4,219,032 — (blank / unused in this row)
- `2␣␣` × 875,735 — see field meaning
- `1␣␣` × 836,826 — see field meaning
- `3␣␣` × 335,855 — see field meaning
- `4␣␣` × 259,268 — see field meaning
- `5␣␣` × 74,304 — see field meaning
- `A␣␣` × 58,092 — see field meaning
- `B␣␣` × 56,122 — see field meaning
- `6␣␣` × 42,192 — see field meaning
- `7␣␣` × 26,425 — see field meaning
- `8␣␣` × 21,001 — see field meaning
- `9␣␣` × 14,944 — see field meaning
- `10␣` × 7,950 — see field meaning
- `13␣` × 7,885 — see field meaning
- `12␣` × 7,081 — see field meaning
- `11␣` × 7,020 — see field meaning
- `UM␣` × 5,899 — see field meaning
- `DFL` × 5,826 — see field meaning
- `15␣` × 5,809 — see field meaning
- `DM␣` × 5,790 — see field meaning
- `DF␣` × 5,619 — see field meaning
- `14␣` × 5,272 — see field meaning
- `C␣␣` × 3,842 — see field meaning
- `TL␣` × 3,507 — see field meaning
- `16␣` × 2,966 — see field meaning
- `D␣␣` × 2,227 — see field meaning
- `4B␣` × 1,851 — see field meaning
- `UML` × 1,848 — see field meaning
- `3B␣` × 1,787 — see field meaning
- `UFL` × 1,644 — see field meaning
- `UF␣` × 1,535 — see field meaning
- `DPL` × 1,396 — see field meaning
- `3A␣` × 1,368 — see field meaning
- `17␣` × 1,275 — see field meaning
- `FL␣` × 1,260 — see field meaning
- `1A␣` × 1,245 — see field meaning
- `DL␣` × 1,203 — see field meaning
- `URL` × 1,173 — see field meaning
- `DML` × 1,139 — see field meaning
- `UPL` × 1,047 — see field meaning
- … and **98** more distinct values

#### Line (cols 37–39) — parser: **no**

- `(blank)` × 5,382,715 — (blank / unused in this row)
- `FL␣` × 491,436 — see field meaning
- `SL␣` × 220,655 — see field meaning
- `ML␣` × 137,822 — see field meaning
- `RL␣` × 72,437 — see field meaning
- `BUS` × 25,871 — see field meaning
- `EL␣` × 25,470 — see field meaning
- `DML` × 18,180 — see field meaning
- `WL␣` × 16,878 — see field meaning
- `E␣␣` × 16,434 — see field meaning
- `3␣␣` × 16,079 — see field meaning
- `UM␣` × 15,038 — see field meaning
- `UML` × 14,900 — see field meaning
- `DM␣` × 14,474 — see field meaning
- `QL␣` × 12,881 — see field meaning
- `C␣␣` × 12,270 — see field meaning
- `2␣␣` × 12,007 — see field meaning
- `UFL` × 11,677 — see field meaning
- `D␣␣` × 10,931 — see field meaning
- `UBF` × 10,567 — see field meaning
- `WFL` × 9,373 — see field meaning
- `5␣␣` × 8,482 — see field meaning
- `LSL` × 8,164 — see field meaning
- `B␣␣` × 8,002 — see field meaning
- `MOL` × 7,860 — see field meaning
- `A␣␣` × 7,755 — see field meaning
- `4␣␣` × 7,188 — see field meaning
- `DKF` × 6,968 — see field meaning
- `6␣␣` × 6,907 — see field meaning
- `DSL` × 6,846 — see field meaning
- `UBS` × 6,043 — see field meaning
- `DFL` × 5,832 — see field meaning
- `NNL` × 5,826 — see field meaning
- `UKF` × 5,792 — see field meaning
- `RVL` × 5,749 — see field meaning
- `USL` × 5,616 — see field meaning
- `SB␣` × 5,574 — see field meaning
- `DBF` × 5,541 — see field meaning
- `DSH` × 5,418 — see field meaning
- `8␣␣` × 5,369 — see field meaning
- … and **225** more distinct values

#### Path (cols 40–42) — parser: **no**

- `(blank)` × 6,534,042 — (blank / unused in this row)
- `FL␣` × 184,673 — see field meaning
- `SL␣` × 68,438 — see field meaning
- `ML␣` × 43,380 — see field meaning
- `EL␣` × 19,619 — see field meaning
- `RL␣` × 17,110 — see field meaning
- `BUS` × 13,815 — see field meaning
- `S␣␣` × 5,380 — see field meaning
- `DKF` × 4,284 — see field meaning
- `2␣␣` × 3,397 — see field meaning
- `DFL` × 3,076 — see field meaning
- `5␣␣` × 2,929 — see field meaning
- `WL␣` × 2,566 — see field meaning
- `UNL` × 1,761 — see field meaning
- `DL␣` × 1,487 — see field meaning
- `DS␣` × 1,388 — see field meaning
- `DKS` × 1,327 — see field meaning
- `DCL` × 1,276 — see field meaning
- `UFL` × 1,272 — see field meaning
- `UEG` × 1,153 — see field meaning
- `1␣␣` × 1,099 — see field meaning
- `UKF` × 1,096 — see field meaning
- `UML` × 1,078 — see field meaning
- `DEL` × 1,074 — see field meaning
- `DM␣` × 1,067 — see field meaning
- `DNL` × 962 — see field meaning
- `DEG` × 902 — see field meaning
- `UKS` × 856 — see field meaning
- `D␣␣` × 844 — see field meaning
- `DSL` × 830 — see field meaning
- `RVF` × 818 — see field meaning
- `3␣␣` × 801 — see field meaning
- `UTS` × 793 — see field meaning
- `DN␣` × 791 — see field meaning
- `BS␣` × 754 — see field meaning
- `USL` × 674 — see field meaning
- `UTF` × 544 — see field meaning
- `4␣␣` × 535 — see field meaning
- `B␣␣` × 476 — see field meaning
- `LW␣` × 373 — see field meaning
- … and **32** more distinct values

#### Activity (cols 43–54) — parser: **partial**

Parser note: Not read; activity inferred as call vs pass from times

- `T␣␣␣␣␣␣␣␣␣␣␣` × 3,522,168 — T=Stops to take up and set down passengers
- `(blank)` × 3,275,674 — (blank)
- `R␣␣␣␣␣␣␣␣␣␣␣` × 22,154 — R=Stops for request only
- `D␣␣␣␣␣␣␣␣␣␣␣` × 20,266 — D=Stops to set down passengers only
- `T␣RM␣␣␣␣␣␣␣␣` × 18,391 — T=Stops to take up and set down passengers; RM=?
- `T␣X␣␣␣␣␣␣␣␣␣` × 16,673 — T=Stops to take up and set down passengers; X=Passes another train at this location
- `X␣␣␣␣␣␣␣␣␣␣␣` × 10,992 — X=Passes another train at this location
- `U␣␣␣␣␣␣␣␣␣␣␣` × 10,595 — U=Stops to take up passengers only
- `OP␣␣␣␣␣␣␣␣␣␣` × 7,754 — OP=?
- `A␣␣␣␣␣␣␣␣␣␣␣` × 5,911 — A=Stops for examination purposes
- `N␣␣␣␣␣␣␣␣␣␣␣` × 4,061 — N=Stops for other than passenger reasons
- `T␣-U␣␣␣␣␣␣␣␣` × 4,002 — T=Stops to take up and set down passengers; -U=Stops to attach vehicles
- `T␣-D␣␣␣␣␣␣␣␣` × 3,980 — T=Stops to take up and set down passengers; -D=Stops to detach vehicles
- `T␣C␣␣␣␣␣␣␣␣␣` × 1,085 — T=Stops to take up and set down passengers; C=?
- `S␣␣␣␣␣␣␣␣␣␣␣` × 898 — S=Stops for railway staff only
- `A␣N␣␣␣␣␣␣␣␣␣` × 844 — A=Stops for examination purposes; N=Stops for other than passenger reasons
- `T␣RM-D␣␣␣␣␣␣` × 621 — T=Stops to take up and set down passengers; RM=?; -D=Stops to detach vehicles
- `T␣RM-U␣␣␣␣␣␣` × 548 — T=Stops to take up and set down passengers; RM=?; -U=Stops to attach vehicles
- `T␣A␣␣␣␣␣␣␣␣␣` × 458 — T=Stops to take up and set down passengers; A=Stops for examination purposes
- `T␣-DK␣␣␣␣␣␣␣` × 410 — T=Stops to take up and set down passengers; -D=Stops to detach vehicles; K=Passenger count point
- `X␣A␣␣␣␣␣␣␣␣␣` × 404 — X=Passes another train at this location; A=Stops for examination purposes
- `T␣-UK␣␣␣␣␣␣␣` × 322 — T=Stops to take up and set down passengers; -U=Stops to attach vehicles; K=Passenger count point
- `TW␣␣␣␣␣␣␣␣␣␣` × 312 — TW=?
- `OPA␣␣␣␣␣␣␣␣␣` × 280 — OP=?; A=Stops for examination purposes
- `A␣X␣␣␣␣␣␣␣␣␣` × 262 — A=Stops for examination purposes; X=Passes another train at this location
- `N␣RM␣␣␣␣␣␣␣␣` × 247 — N=Stops for other than passenger reasons; RM=?
- `OPRM␣␣␣␣␣␣␣␣` × 190 — OP=?; RM=?
- `RMN␣␣␣␣␣␣␣␣␣` × 186 — RM=?; N=Stops for other than passenger reasons
- `R␣TW␣␣␣␣␣␣␣␣` × 160 — R=Stops for request only; TW=?
- `T␣-URM␣␣␣␣␣␣` × 120 — T=Stops to take up and set down passengers; -U=Stops to attach vehicles; RM=?
- `T␣K␣␣␣␣␣␣␣␣␣` × 100 — T=Stops to take up and set down passengers; K=Passenger count point
- `U␣K␣␣␣␣␣␣␣␣␣` × 98 — U=Stops to take up passengers only; K=Passenger count point
- `X␣U␣␣␣␣␣␣␣␣␣` × 96 — X=Passes another train at this location; U=Stops to take up passengers only
- `X␣D␣␣␣␣␣␣␣␣␣` × 95 — X=Passes another train at this location; D=Stops to set down passengers only
- `T␣-DRM␣␣␣␣␣␣` × 94 — T=Stops to take up and set down passengers; -D=Stops to detach vehicles; RM=?
- `D␣RM␣␣␣␣␣␣␣␣` × 89 — D=Stops to set down passengers only; RM=?
- `U␣X␣␣␣␣␣␣␣␣␣` × 88 — U=Stops to take up passengers only; X=Passes another train at this location
- `N␣A␣␣␣␣␣␣␣␣␣` × 87 — N=Stops for other than passenger reasons; A=Stops for examination purposes
- `C␣A␣␣␣␣␣␣␣␣␣` × 81 — C=?; A=Stops for examination purposes
- `N␣X␣␣␣␣␣␣␣␣␣` × 75 — N=Stops for other than passenger reasons; X=Passes another train at this location
- … and **64** more distinct values

#### Engineering Allowance (cols 55–56) — parser: **no**

- `(blank)` × 6,557,512 — (blank / unused in this row)
- `1␣` × 335,941 — see field meaning
- `2␣` × 18,183 — see field meaning
- `5␣` × 8,930 — see field meaning
- `3␣` × 2,796 — see field meaning
- `␣H` × 2,178 — see field meaning
- `4␣` × 1,994 — see field meaning
- `1H` × 1,914 — see field meaning
- `9␣` × 723 — see field meaning
- `2H` × 645 — see field meaning
- `15` × 323 — see field meaning
- `10` × 237 — see field meaning
- `7␣` × 155 — see field meaning
- `3H` × 124 — see field meaning
- `8␣` × 123 — see field meaning
- `6␣` × 96 — see field meaning
- `8H` × 48 — see field meaning
- `7H` × 28 — see field meaning
- `5H` × 20 — see field meaning
- `4H` × 14 — see field meaning
- `9H` × 13 — see field meaning
- `30` × 12 — see field meaning
- `6H` × 9 — see field meaning
- `20` × 5 — see field meaning
- `27` × 1 — see field meaning
- `12` × 1 — see field meaning
- `21` × 1 — see field meaning
- `23` × 1 — see field meaning
- `16` × 1 — see field meaning

#### Pathing Allowance (cols 57–58) — parser: **no**

- `(blank)` × 6,547,206 — (blank / unused in this row)
- `␣H` × 146,585 — see field meaning
- `1␣` × 112,410 — see field meaning
- `1H` × 41,366 — see field meaning
- `2␣` × 38,074 — see field meaning
- `2H` × 15,028 — see field meaning
- `3␣` × 13,454 — see field meaning
- `3H` × 5,591 — see field meaning
- `4␣` × 4,658 — see field meaning
- `4H` × 2,506 — see field meaning
- `5␣` × 1,973 — see field meaning
- `6␣` × 830 — see field meaning
- `5H` × 750 — see field meaning
- `7␣` × 320 — see field meaning
- `6H` × 291 — see field meaning
- `15` × 291 — see field meaning
- `8H` × 223 — see field meaning
- `7H` × 164 — see field meaning
- `8␣` × 85 — see field meaning
- `9␣` × 76 — see field meaning
- `10` × 71 — see field meaning
- `9H` × 42 — see field meaning
- `11` × 27 — see field meaning
- `12` × 3 — see field meaning
- `13` × 2 — see field meaning
- `19` × 2 — see field meaning

#### Performance Allowance (cols 59–60) — parser: **no**

- `(blank)` × 6,654,345 — (blank / unused in this row)
- `1␣` × 140,687 — see field meaning
- `␣H` × 114,895 — see field meaning
- `1H` × 11,765 — see field meaning
- `2␣` × 8,599 — see field meaning
- `3␣` × 715 — see field meaning
- `2H` × 653 — see field meaning
- `4␣` × 125 — see field meaning
- `5␣` × 66 — see field meaning
- `3H` × 47 — see field meaning
- `6␣` × 30 — see field meaning
- `5H` × 27 — see field meaning
- `9␣` × 20 — see field meaning
- `4H` × 17 — see field meaning
- `7␣` × 12 — see field meaning
- `8␣` × 9 — see field meaning
- `6H` × 8 — see field meaning
- `9H` × 3 — see field meaning
- `7H` × 3 — see field meaning
- `8H` × 2 — see field meaning

## `LT` — Terminating Location (423,591 rows)

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant LT | yes | 423,591 | 1 | `LT`×423591 |
| Location | 3–10 | TIPLOC + suffix | partial — TIPLOC only (cols 3–9) | 423,591 | 932 | _place names (TIPLOC codes)_ (not listed)<br>932 distinct; 0 blank |
| Scheduled Arrival Time | 11–15 | Working arrival | partial — Fallback when public arrival blank | 423,591 | 2687 | _train times_ (not listed)<br>2,687 distinct; 0 blank |
| Public Arrival Time | 16–19 | Advertised arrival; 0000 = none | yes | 423,591 | 1439 | _train times_ (not listed)<br>1,439 distinct; 0 blank |
| Platform | 20–22 | Planned platform | no | 304,338 | 136 | `(blank)`×119253<br>`1␣␣`×61055<br>`2␣␣`×56931<br>`3␣␣`×43888<br>`4␣␣`×27979<br>`5␣␣`×19700<br>`6␣␣`×12711<br>`7␣␣`×8099<br>… |
| Path | 23–25 | Arrival path code | no | 30,367 | 43 | `(blank)`×393224<br>`BUS`×9348<br>`SL␣`×4597<br>`FL␣`×3495<br>`EL␣`×1719<br>`NLL`×1633<br>`DEG`×1368<br>`WL␣`×1315<br>… |
| Activity | 26–37 | Up to 6×2-char codes; first is TF | no — Parser hardcodes activity='destination' | 423,591 | 20 | `TF␣␣␣␣␣␣␣␣␣␣`×421920<br>`TF-U␣␣␣␣␣␣␣␣`×521<br>`TF-D␣␣␣␣␣␣␣␣`×357<br>`TFN␣␣␣␣␣␣␣␣␣`×354<br>`TFRM␣␣␣␣␣␣␣␣`×253<br>`TFD␣␣␣␣␣␣␣␣␣`×40<br>`TFPR␣␣␣␣␣␣␣␣`×36<br>`TFN␣PR␣␣␣␣␣␣`×30<br>… |
| Spare | 38–80 | Unused | no | 0 | 1 | `(blank)`×423591 |

### `LT` value detail

#### Record Identity (cols 1–2) — parser: **yes**

- `LT` × 423,591 — see field meaning

#### Location (cols 3–10) — parser: **partial**

Parser note: TIPLOC only (cols 3–9)

- _place names (TIPLOC codes)_ — literals not listed
- Distinct: **932**; non-blank rows: **423,591**; blank: **0**

#### Scheduled Arrival Time (cols 11–15) — parser: **partial**

Parser note: Fallback when public arrival blank

- _train times_ — literals not listed
- Distinct: **2,687**; non-blank rows: **423,591**; blank: **0**

#### Public Arrival Time (cols 16–19) — parser: **yes**

- _train times_ — literals not listed
- Distinct: **1,439**; non-blank rows: **423,591**; blank: **0**

#### Platform (cols 20–22) — parser: **no**

- `(blank)` × 119,253 — (blank / unused in this row)
- `1␣␣` × 61,055 — see field meaning
- `2␣␣` × 56,931 — see field meaning
- `3␣␣` × 43,888 — see field meaning
- `4␣␣` × 27,979 — see field meaning
- `5␣␣` × 19,700 — see field meaning
- `6␣␣` × 12,711 — see field meaning
- `7␣␣` × 8,099 — see field meaning
- `8␣␣` × 6,723 — see field meaning
- `9␣␣` × 6,371 — see field meaning
- `11␣` × 6,244 — see field meaning
- `10␣` × 5,054 — see field meaning
- `13␣` × 4,348 — see field meaning
- `12␣` × 4,292 — see field meaning
- `14␣` × 4,135 — see field meaning
- `15␣` × 3,586 — see field meaning
- `0␣␣` × 2,576 — see field meaning
- `B␣␣` × 2,242 — see field meaning
- `16␣` × 2,088 — see field meaning
- `17␣` × 2,044 — see field meaning
- `3A␣` × 1,800 — see field meaning
- `1A␣` × 1,361 — see field meaning
- `18␣` × 1,340 — see field meaning
- `4A␣` × 1,340 — see field meaning
- `19␣` × 1,242 — see field meaning
- `3B␣` × 1,154 — see field meaning
- `BAY` × 1,049 — see field meaning
- `2A␣` × 897 — see field meaning
- `4B␣` × 887 — see field meaning
- `7B␣` × 697 — see field meaning
- `13B` × 630 — see field meaning
- `24␣` × 585 — see field meaning
- `7A␣` × 579 — see field meaning
- `21␣` × 572 — see field meaning
- `1B␣` × 544 — see field meaning
- `5B␣` × 530 — see field meaning
- `DPL` × 519 — see field meaning
- `D␣␣` × 417 — see field meaning
- `22␣` × 387 — see field meaning
- `2B␣` × 382 — see field meaning
- … and **96** more distinct values

#### Path (cols 23–25) — parser: **no**

- `(blank)` × 393,224 — (blank / unused in this row)
- `BUS` × 9,348 — see field meaning
- `SL␣` × 4,597 — see field meaning
- `FL␣` × 3,495 — see field meaning
- `EL␣` × 1,719 — see field meaning
- `NLL` × 1,633 — see field meaning
- `DEG` × 1,368 — see field meaning
- `WL␣` × 1,315 — see field meaning
- `X␣␣` × 1,247 — see field meaning
- `NL␣` × 856 — see field meaning
- `URL` × 764 — see field meaning
- `Z␣␣` × 757 — see field meaning
- `DEL` × 512 — see field meaning
- `W␣␣` × 474 — see field meaning
- `DL␣` × 359 — see field meaning
- `DFL` × 318 — see field meaning
- `RL␣` × 278 — see field meaning
- `USL` × 267 — see field meaning
- `DM␣` × 160 — see field meaning
- `UFL` × 130 — see field meaning
- `Y␣␣` × 101 — see field meaning
- `DB␣` × 101 — see field meaning
- `DSL` × 89 — see field meaning
- `UNL` × 68 — see field meaning
- `UTS` × 61 — see field meaning
- `RVF` × 60 — see field meaning
- `BS␣` × 54 — see field meaning
- `UM␣` × 47 — see field meaning
- `SHP` × 33 — see field meaning
- `UML` × 27 — see field meaning
- `DTS` × 26 — see field meaning
- `D␣␣` × 23 — see field meaning
- `UTL` × 14 — see field meaning
- `ML␣` × 14 — see field meaning
- `DML` × 13 — see field meaning
- `UTF` × 9 — see field meaning
- `C␣␣` × 8 — see field meaning
- `RVS` × 7 — see field meaning
- `UR␣` × 6 — see field meaning
- `B␣␣` × 4 — see field meaning
- `UB␣` × 2 — see field meaning
- `DTF` × 2 — see field meaning
- `DSH` × 1 — see field meaning

#### Activity (cols 26–37) — parser: **no**

Parser note: Parser hardcodes activity='destination'

- `TF␣␣␣␣␣␣␣␣␣␣` × 421,920 — TF=Train finishes
- `TF-U␣␣␣␣␣␣␣␣` × 521 — TF=Train finishes; -U=Stops to attach vehicles
- `TF-D␣␣␣␣␣␣␣␣` × 357 — TF=Train finishes; -D=Stops to detach vehicles
- `TFN␣␣␣␣␣␣␣␣␣` × 354 — TF=Train finishes; N=Stops for other than passenger reasons
- `TFRM␣␣␣␣␣␣␣␣` × 253 — TF=Train finishes; RM=?
- `TFD␣␣␣␣␣␣␣␣␣` × 40 — TF=Train finishes; D=Stops to set down passengers only
- `TFPR␣␣␣␣␣␣␣␣` × 36 — TF=Train finishes; PR=?
- `TFN␣PR␣␣␣␣␣␣` × 30 — TF=Train finishes; N=Stops for other than passenger reasons; PR=?
- `TFT␣␣␣␣␣␣␣␣␣` × 24 — TF=Train finishes; T=Stops to take up and set down passengers
- `TFX␣␣␣␣␣␣␣␣␣` × 20 — TF=Train finishes; X=Passes another train at this location
- `TFT␣-U␣␣␣␣␣␣` × 16 — TF=Train finishes; T=Stops to take up and set down passengers; -U=Stops to attach vehicles
- `TFAE␣␣␣␣␣␣␣␣` × 5 — TF=Train finishes; AE=?
- `TFC␣␣␣␣␣␣␣␣␣` × 4 — TF=Train finishes; C=?
- `TF-URM␣␣␣␣␣␣` × 3 — TF=Train finishes; -U=Stops to attach vehicles; RM=?
- `TFT␣RM␣␣␣␣␣␣` × 2 — TF=Train finishes; T=Stops to take up and set down passengers; RM=?
- `TFT␣-UX␣␣␣␣␣` × 2 — TF=Train finishes; T=Stops to take up and set down passengers; -U=Stops to attach vehicles; X=Passes another train at this location
- `TFRM-U␣␣␣␣␣␣` × 1 — TF=Train finishes; RM=?; -U=Stops to attach vehicles
- `TFOP␣␣␣␣␣␣␣␣` × 1 — TF=Train finishes; OP=?
- `TFRMOP␣␣␣␣␣␣` × 1 — TF=Train finishes; RM=?; OP=?
- `TFA␣␣␣␣␣␣␣␣␣` × 1 — TF=Train finishes; A=Stops for examination purposes

## `ZZ` — Trailer (1 rows)

| Field | Cols | Likely meaning | Parser uses? | Non-blank | Distinct | Observed values |
| --- | --- | --- | --- | ---: | ---: | --- |
| Record Identity | 1–2 | Constant ZZ — end of file | yes — Stops the body scan | 1 | 1 | `ZZ`×1 |
| Spare | 3–80 | Unused | no | 0 | 1 | `(blank)`×1 |

### `ZZ` value detail

#### Record Identity (cols 1–2) — parser: **yes**

Parser note: Stops the body scan

- `ZZ` × 1 — see field meaning

## Parser coverage summary

| Use | Meaning |
| --- | --- |
| yes | Field value is read and affects stored journeys / tipCrs / header gate |
| partial | Record handled, but only part of the field (or a fallback path) is used |
| no | Present in the feed; ignored by current parsers |

In this file’s record types: **21** used, **11** partial, **98** unused fields.

