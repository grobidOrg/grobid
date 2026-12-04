# BlingFire sentence segmentation models

Models used by `BlingFireSentenceDetector`, one per language: `en`, `de` and `fr`. Text in another language is
segmented with the English model.

Each `sbd.bin` is a [BlingFire](https://github.com/microsoft/BlingFire) sentence breaking automaton compiled from
the `wbd.lex.utf8` rules next to it. The rules are BlingFire's sentence breaking rules (`ldbsrc/sbd/wbd.lex.utf8`,
MIT License, Copyright (c) Microsoft Corporation) customised for scientific and technical text:

- additional abbreviations after which a period does not end a sentence (`CustomAbbreviations`: e.g. `Fig`, `Figs`,
  `Vol`, `Proc`, `Natl`, `Acad`, `Sci`, `Biol`, `Biochem`), with German abbreviations (e.g. `bzw`, `usw`, `z.B`) in the
  German rules and French abbreviations (e.g. `réf`, `p.ex`, `c.-à-d`) in the French rules;
- in the German rules, English abbreviations that are also German words (e.g. `an`, `am`, `in`) are removed;
- a bullet or number at the start of a text (`1.`, `a)`, `(ii)`) does not end a sentence when it is followed by a
  capitalised word.

## Rebuilding a model

With the BlingFire tools built from source (see the
[BlingFire wiki](https://github.com/microsoft/BlingFire/wiki/How-to-change-linguistic-resources)):

```console
# the compiled tools (fa_*) and BlingFire/scripts must be on the PATH, and the scripts need
# Perl older than 5.30 (they assign $[, which later Perl versions reject)
export PATH=/path/to/perl-5.26/bin:/path/to/BlingFire/build:/path/to/BlingFire/scripts:$PATH

cp grobid-home/sentence-segmentation/blingfire/en/wbd.lex.utf8 BlingFire/ldbsrc/sbd/wbd.lex.utf8
cd BlingFire/ldbsrc
mkdir -p sbd/tmp
make -f Makefile.gnu lang=sbd clean all
cp ldb/sbd.bin ../../grobid-home/sentence-segmentation/blingfire/en/sbd.bin
```

The build is deterministic: compiling the `wbd.lex.utf8` files in this directory reproduces the `sbd.bin` files byte
for byte.
