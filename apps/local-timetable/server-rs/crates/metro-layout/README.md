# `metro-layout` (Rust `good_lp` + HiGHS)

Standalone crate (`E5-S7` / `SCRUM-148`) porting `apps/local-timetable/server/layout/metro_layout.py` to Rust with JSON input/output parity (`{ "stations": [...], "edges": [...] }`).

Excluded from the parent `server-rs` Cargo workspace so `cmake` / HiGHS C++ are only required when building this Lambda image (never on `t4g.micro`).

## Usage

Single schematic (legacy parity):
```bash
metro-layout --input layout-in.json --time-limit-sec 840 > network-schematic.json
```

Filtered by TOC allow-list (`LM` first, extensible to other TOCs):
```bash
metro-layout --input layout-in.json --tocs LM --time-limit-sec 840 > network-schematic-lm.json
metro-layout --input layout-in.json --tocs LM,VT --output-dir ./out
```

## Build (arm64 Docker)

```bash
docker build --platform linux/arm64 -t urt-lt-metro-layout:local apps/local-timetable/server-rs/crates/metro-layout
```
