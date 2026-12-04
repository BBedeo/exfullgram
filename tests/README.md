# Plugin Corpus Verification Suite

Static checks executed over a corpus of exteraGram plugins. Requires standard CPython only — no JVM
or Android device needed.

```bash
python3 -m pytest tests/ -q
```

A full run takes ~5 minutes, mostly spent parsing the R8 `mapping.txt` and walking the AST of ~800 plugins.

## Corpus Setup

The plugin corpus is excluded from git (~77 MB). By default tests look under
`/home/coral/openExtera/plugin-corpus`, overridable via environment variables:

| Variable | Contents |
|---|---|
| `EXTERALESS_PLUGIN_CORPUS` | Directory of single-file `*.plugin` Python scripts |
| `EXTERALESS_PLUGIN_ARCHIVES` | Directory of multi-file `*.eaf` ZIP plugin archives |

If these directories are absent, corpus tests skip cleanly rather than failing.

To rebuild the corpus from scratch: combine exported plugin channels (`ChatExport_*`) with
`git clone https://github.com/KangelPlugins/Plugins-Store` and deduplicate by file SHA-256.
`.eaf` archives belong in a separate directory because they are ZIP packages rather than plain Python.

## Baselines

`tests/baselines/*.json` records known unported gaps at snapshot time. Tests fail only on regressions
outside the baseline (avoiding constant noise across unported Java classes). Once a gap is closed,
remove its entry from the baseline JSON; stale resolved entries are reported in test diagnostics
without failing the run.

## R8 Mapping Checks

Shrinking checks read `TMessagesProj/build/outputs/mapping/release/`. If mapping artifacts are missing
or older than `proguard-rules.pro`, R8 checks skip with the missing/stale rule details so stale green
results never mask broken keep rules.
