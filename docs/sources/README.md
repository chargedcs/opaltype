# Data sources

These archives contain the inputs used to make the data packs shipped with Opaltype. Regeneration instructions are in the [development guide](../development.md#dependencies-and-data).

| Source archive | Contents and licence |
| --- | --- |
| [Typing data](typing-data.tar.gz) | Canadian English and French Hunspell dictionaries and affix files, 2018 FrequencyWords lists, and Unicode 17 emoji test data. Each retains its upstream licence. See the entries below. |
| [English–French FreeDict](eng-fra-0.1.6.tar.xz) and [French–English FreeDict](fra-eng-0.4.1.tar.xz) | The original FreeDict source archives, including their copyright and licence files. Opaltype extracts and normalizes the headwords, parts of speech and translations. |
| [Dakshina Bangla training lexicon](dakshina-bn-train.tsv.gz) | The original Bangla training word list from Dakshina v1.0, compressed for distribution. Opaltype filters and ranks the transliterations under CC BY-SA 4.0. |

- `en-CA.dic` and `en-CA.aff` come from [Canadian English Hunspell](https://github.com/wooorm/dictionaries/tree/main/dictionaries/en-CA). [Canadian English licence](../../app/src/main/assets/licenses/en-CA.txt)
- `fr.dic` and `fr.aff` come from [Grammalecte's French dictionary as distributed by wooorm/dictionaries](https://github.com/wooorm/dictionaries/tree/main/dictionaries/fr) under MPL 2.0. [Upstream notice](../../app/src/main/assets/licenses/fr.txt) · [MPL 2.0](https://www.mozilla.org/en-US/MPL/2.0/)
- `en.freq` and `fr.freq` come from [FrequencyWords' 2018 word lists](https://github.com/hermitdave/FrequencyWords/tree/master/content/2018). Opaltype checks common words against Hunspell and uses the frequency lists to rank accepted spellings. The ranking data is CC BY-SA 4.0. [Attribution and licence](../../app/src/main/assets/licenses/NOTICE.md)
- `emoji-test.txt` is the [Unicode 17.0 emoji test data](https://unicode.org/Public/17.0.0/emoji/emoji-test.txt) under [Unicode License v3](../../app/src/main/assets/licenses/Unicode.txt). Opaltype extracts fully qualified sequences, category labels and names.

For overall attribution, including Inter and online Noto Emoji media, see [Third-party notices](../../app/src/main/assets/licenses/NOTICE.md).
