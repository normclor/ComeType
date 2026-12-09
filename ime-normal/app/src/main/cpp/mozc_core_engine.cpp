#include "mozc_core_engine.h"

#include <algorithm>
#include <cctype>
#include <fstream>
#include <sstream>
#include <unordered_set>

namespace antigravity::mozc {

namespace {

struct RomajiRule {
    const char* romaji;
    const char* kana;
};

// Ordered longest-first or checked via exact match
const RomajiRule ROMAJI_TABLE[] = {
    // 4-char
    {"ltsu", "っ"}, {"xtsu", "っ"},
    // 3-char yoon & small kana
    {"kya", "きゃ"}, {"kyu", "きゅ"}, {"kyo", "きょ"},
    {"gya", "ぎゃ"}, {"gyu", "ぎゅ"}, {"gyo", "ぎょ"},
    {"sha", "しゃ"}, {"shu", "しゅ"}, {"sho", "しょ"},
    {"sya", "しゃ"}, {"syu", "しゅ"}, {"syo", "しょ"},
    {"shi", "し"},
    {"ja",  "じゃ"}, {"ju",  "じゅ"}, {"jo",  "じょ"},
    {"jya", "じゃ"}, {"jyu", "じゅ"}, {"jyo", "じょ"},
    {"zya", "じゃ"}, {"zyu", "じゅ"}, {"zyo", "じょ"},
    {"cha", "ちゃ"}, {"chu", "ちゅ"}, {"cho", "ちょ"},
    {"tya", "ちゃ"}, {"tyu", "ちゅ"}, {"tyo", "ちょ"},
    {"chi", "ち"}, {"tsu", "つ"},
    {"dya", "ぢゃ"}, {"dyu", "ぢゅ"}, {"dyo", "ぢょ"},
    {"nya", "にゃ"}, {"nyu", "にゅ"}, {"nyo", "にょ"},
    {"hya", "ひゃ"}, {"hyu", "ひゅ"}, {"hyo", "ひょ"},
    {"bya", "びゃ"}, {"byu", "びゅ"}, {"byo", "びょ"},
    {"pya", "ぴゃ"}, {"pyu", "ぴゅ"}, {"pyo", "ぴょ"},
    {"mya", "みゃ"}, {"myu", "みゅ"}, {"myo", "みょ"},
    {"rya", "りゃ"}, {"ryu", "りゅ"}, {"ryo", "りょ"},
    {"tha", "てゃ"}, {"thi", "てぃ"}, {"thu", "てゅ"}, {"the", "てぇ"}, {"tho", "てょ"},
    {"dha", "でゃ"}, {"dhi", "でぃ"}, {"dhu", "でゅ"}, {"dhe", "でぇ"}, {"dho", "でょ"},
    {"xya", "ゃ"}, {"xyu", "ゅ"}, {"xyo", "ょ"},
    {"lya", "ゃ"}, {"lyu", "ゅ"}, {"lyo", "ょ"},
    {"xwa", "ゎ"}, {"lwa", "ゎ"},
    {"xtu", "っ"}, {"ltu", "っ"},
    // 2-char
    {"ka", "か"}, {"ki", "き"}, {"ku", "く"}, {"ke", "け"}, {"ko", "こ"},
    {"ga", "が"}, {"gi", "ぎ"}, {"gu", "ぐ"}, {"ge", "げ"}, {"go", "ご"},
    {"sa", "さ"}, {"si", "し"}, {"su", "す"}, {"se", "せ"}, {"so", "そ"},
    {"za", "ざ"}, {"zi", "じ"}, {"zu", "ず"}, {"ze", "ぜ"}, {"zo", "ぞ"},
    {"ji", "じ"},
    {"ta", "た"}, {"ti", "ち"}, {"tu", "つ"}, {"te", "て"}, {"to", "と"},
    {"da", "だ"}, {"di", "ぢ"}, {"du", "づ"}, {"de", "で"}, {"do", "ど"},
    {"na", "な"}, {"ni", "に"}, {"nu", "ぬ"}, {"ne", "ね"}, {"no", "の"},
    {"nn", "ん"}, {"n'", "ん"},
    {"ha", "は"}, {"hi", "ひ"}, {"hu", "ふ"}, {"he", "へ"}, {"ho", "ほ"},
    {"fa", "ふぁ"}, {"fi", "ふぃ"}, {"fu", "ふ"}, {"fe", "ふぇ"}, {"fo", "ふぉ"},
    {"ba", "ば"}, {"bi", "び"}, {"bu", "ぶ"}, {"be", "べ"}, {"bo", "ぼ"},
    {"pa", "ぱ"}, {"pi", "ぴ"}, {"pu", "ぷ"}, {"pe", "ぺ"}, {"po", "ぽ"},
    {"ma", "ま"}, {"mi", "み"}, {"mu", "む"}, {"me", "め"}, {"mo", "も"},
    {"ya", "や"}, {"yu", "ゆ"}, {"yo", "よ"},
    {"ra", "ら"}, {"ri", "り"}, {"ru", "る"}, {"re", "れ"}, {"ro", "ろ"},
    {"wa", "わ"}, {"wi", "うぃ"}, {"we", "うぇ"}, {"wo", "を"},
    {"va", "ゔぁ"}, {"vi", "ゔぃ"}, {"vu", "ゔ"}, {"ve", "ゔぇ"}, {"vo", "ゔぉ"},
    {"xa", "ぁ"}, {"xi", "ぃ"}, {"xu", "ぅ"}, {"xe", "ぇ"}, {"xo", "ぉ"},
    {"la", "ぁ"}, {"li", "ぃ"}, {"lu", "ぅ"}, {"le", "ぇ"}, {"lo", "ぉ"},
    // 1-char
    {"a", "あ"}, {"i", "い"}, {"u", "う"}, {"e", "え"}, {"o", "お"},
    {"-", "ー"}
};

bool isVowel(char c) {
    return c == 'a' || c == 'i' || c == 'u' || c == 'e' || c == 'o';
}

bool isConsonant(char c) {
    return c >= 'a' && c <= 'z' && !isVowel(c);
}

std::string toLowerAscii(const std::string& s) {
    std::string out = s;
    for (char& c : out) {
        c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    }
    return out;
}

bool startsWith(const std::string& str, const std::string& prefix) {
    return str.size() >= prefix.size() && str.compare(0, prefix.size(), prefix) == 0;
}

} // namespace

MozcCoreEngine::MozcCoreEngine() {
    initSystemDictionaries();
}

void MozcCoreEngine::initialize(const std::string& historyFilePath) {
    historyPath_ = historyFilePath;
    loadHistory();
}

void MozcCoreEngine::setJapaneseMode(bool isJapanese) {
    japaneseMode_ = isJapanese;
}

void MozcCoreEngine::setLearningEnabled(bool enabled) {
    learningEnabled_ = enabled;
}

void MozcCoreEngine::clearHistory() {
    historyBoost_.clear();
    if (!historyPath_.empty()) {
        std::ofstream ofs(historyPath_, std::ios::trunc);
    }
}

void MozcCoreEngine::reloadUserDictionary(const std::vector<DictEntry>& entries) {
    userDict_ = entries;
}

void MozcCoreEngine::sortSystemDictionaries() {
    std::sort(systemJpDict_.begin(), systemJpDict_.end(), [](const DictEntry& a, const DictEntry& b) {
        if (a.reading != b.reading) return a.reading < b.reading;
        if (a.baseCost != b.baseCost) return a.baseCost < b.baseCost;
        return a.word < b.word;
    });
    std::sort(systemEnDict_.begin(), systemEnDict_.end(), [](const EnDictEntry& a, const EnDictEntry& b) {
        if (a.word != b.word) return a.word < b.word;
        return a.rank < b.rank;
    });
}

void MozcCoreEngine::loadSystemDictionaries(const std::string& jpTsv, const std::string& enTsv) {
    loadSystemDictionariesFromFiles(jpTsv, enTsv, {});
}

void MozcCoreEngine::loadSystemDictionariesFromFiles(
    const std::string& baseJpTsv,
    const std::string& enTsv,
    const std::vector<std::string>& extraJpFilePaths
) {
    initSystemDictionaries();
    std::unordered_set<std::string> existingJp;
    existingJp.reserve(systemJpDict_.size() + 81920);
    for (const auto& e : systemJpDict_) {
        existingJp.insert(e.reading + "\t" + e.word);
    }

    auto parseJpLine = [&](const std::string& rawLine) {
        if (systemJpDict_.size() >= MAX_SYSTEM_JP_ENTRIES) return;
        std::string line = rawLine;
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.empty() || line[0] == '#') return;
        size_t t1 = line.find('\t');
        if (t1 == std::string::npos) return;
        size_t t2 = line.find('\t', t1 + 1);
        std::string reading = line.substr(0, t1);
        std::string word;
        int cost = 3000;
        if (t2 == std::string::npos) {
            word = line.substr(t1 + 1);
        } else {
            word = line.substr(t1 + 1, t2 - t1 - 1);
            cost = std::atoi(line.substr(t2 + 1).c_str());
        }
        if (reading.empty() || word.empty()) return;
        if (existingJp.insert(reading + "\t" + word).second) {
            systemJpDict_.push_back({std::move(reading), std::move(word), "名詞", cost});
        }
    };

    if (!baseJpTsv.empty()) {
        std::istringstream iss(baseJpTsv);
        std::string line;
        while (std::getline(iss, line)) {
            if (systemJpDict_.size() >= MAX_SYSTEM_JP_ENTRIES) break;
            parseJpLine(line);
        }
    }

    for (const auto& path : extraJpFilePaths) {
        if (path.empty() || systemJpDict_.size() >= MAX_SYSTEM_JP_ENTRIES) continue;
        std::ifstream ifs(path);
        if (!ifs.is_open()) continue;
        std::string line;
        while (std::getline(ifs, line)) {
            if (systemJpDict_.size() >= MAX_SYSTEM_JP_ENTRIES) break;
            parseJpLine(line);
        }
    }

    if (!enTsv.empty()) {
        std::unordered_set<std::string> existingEn;
        existingEn.reserve(systemEnDict_.size() + 16384);
        for (const auto& e : systemEnDict_) {
            existingEn.insert(toLowerAscii(e.word));
        }
        std::istringstream iss(enTsv);
        std::string line;
        int fallbackRank = 1000;
        while (std::getline(iss, line)) {
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.empty() || line[0] == '#') continue;
            size_t t1 = line.find('\t');
            std::string word = (t1 == std::string::npos) ? line : line.substr(0, t1);
            int rank = (t1 == std::string::npos) ? fallbackRank++ : std::atoi(line.substr(t1 + 1).c_str());
            if (word.empty()) continue;
            std::string lower = toLowerAscii(word);
            if (existingEn.insert(lower).second) {
                systemEnDict_.push_back({std::move(word), rank});
            }
        }
    }
    sortSystemDictionaries();
}

void MozcCoreEngine::reset() {
    committedHiragana_.clear();
    pendingRomaji_.clear();
    rawEnglish_.clear();
}

void MozcCoreEngine::popLastUtf8Char(std::string& s) {
    if (s.empty()) return;
    size_t i = s.size() - 1;
    while (i > 0 && (static_cast<unsigned char>(s[i]) & 0xC0) == 0x80) {
        --i;
    }
    s.erase(i);
}

std::string MozcCoreEngine::hiraganaToKatakana(const std::string& utf8) {
    // UTF-8 Hiragana U+3041..U+3096 -> Katakana U+30A1..U+30F6 (+0x60)
    std::string out;
    out.reserve(utf8.size());
    size_t i = 0;
    while (i < utf8.size()) {
        unsigned char b0 = static_cast<unsigned char>(utf8[i]);
        if (b0 < 0x80) {
            out.push_back(utf8[i]);
            i += 1;
        } else if ((b0 & 0xE0) == 0xC0 && i + 1 < utf8.size()) {
            out.append(utf8, i, 2);
            i += 2;
        } else if ((b0 & 0xF0) == 0xE0 && i + 2 < utf8.size()) {
            unsigned char b1 = static_cast<unsigned char>(utf8[i + 1]);
            unsigned char b2 = static_cast<unsigned char>(utf8[i + 2]);
            uint32_t cp = ((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F);
            if (cp >= 0x3041 && cp <= 0x3096) {
                cp += 0x60;
                out.push_back(static_cast<char>(0xE0 | ((cp >> 12) & 0x0F)));
                out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
                out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
            } else {
                out.append(utf8, i, 3);
            }
            i += 3;
        } else if ((b0 & 0xF8) == 0xF0 && i + 3 < utf8.size()) {
            out.append(utf8, i, 4);
            i += 4;
        } else {
            out.push_back(utf8[i]);
            i += 1;
        }
    }
    return out;
}

void MozcCoreEngine::processRomajiChar(char ch) {
    char lower = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    if ((lower < 'a' || lower > 'z') && lower != '-' && lower != '\'') {
        if (!pendingRomaji_.empty()) {
            if (pendingRomaji_ == "n") {
                committedHiragana_ += "ん";
            } else {
                committedHiragana_ += pendingRomaji_;
            }
            pendingRomaji_.clear();
        }
        committedHiragana_.push_back(ch);
        return;
    }

    // Handle 'n' + consonant (except n, y, vowel, ') -> "ん" + new consonant
    if (pendingRomaji_ == "n" && lower != 'n' && lower != 'y' && !isVowel(lower) && lower != '\'') {
        committedHiragana_ += "ん";
        pendingRomaji_.clear();
    }

    // Double consonant gemination (e.g. kk -> っk, tt -> っt)
    if (pendingRomaji_.size() == 1 &&
        isConsonant(pendingRomaji_[0]) &&
        pendingRomaji_[0] == lower &&
        lower != 'n') {
        committedHiragana_ += "っ";
        // keep single consonant in pendingRomaji_
        return;
    }

    pendingRomaji_.push_back(lower);

    // Exact match in ROMAJI_TABLE
    for (const auto& rule : ROMAJI_TABLE) {
        if (pendingRomaji_ == rule.romaji) {
            committedHiragana_ += rule.kana;
            pendingRomaji_.clear();
            return;
        }
    }

    // Check if pendingRomaji_ is a valid prefix of any rule
    bool isPrefix = false;
    for (const auto& rule : ROMAJI_TABLE) {
        if (startsWith(rule.romaji, pendingRomaji_)) {
            isPrefix = true;
            break;
        }
    }
    if (!isPrefix) {
        // Flush earlier char(s) and retry last char
        char last = pendingRomaji_.back();
        pendingRomaji_.pop_back();
        committedHiragana_ += pendingRomaji_;
        pendingRomaji_.clear();
        if (last != '\'' && last != '-') {
            pendingRomaji_.push_back(last);
            for (const auto& rule : ROMAJI_TABLE) {
                if (pendingRomaji_ == rule.romaji) {
                    committedHiragana_ += rule.kana;
                    pendingRomaji_.clear();
                    break;
                }
            }
        } else if (last == '-') {
            committedHiragana_ += "ー";
        }
    }
}

MozcState MozcCoreEngine::inputChar(char ch) {
    if (japaneseMode_) {
        processRomajiChar(ch);
    } else {
        rawEnglish_.push_back(ch);
    }
    return currentState();
}

MozcState MozcCoreEngine::backspace() {
    if (japaneseMode_) {
        if (!pendingRomaji_.empty()) {
            pendingRomaji_.pop_back();
        } else if (!committedHiragana_.empty()) {
            popLastUtf8Char(committedHiragana_);
        }
    } else {
        if (!rawEnglish_.empty()) {
            popLastUtf8Char(rawEnglish_);
        }
    }
    return currentState();
}

std::string MozcCoreEngine::commitCandidate(int index) {
    MozcState st = currentState();
    std::string chosen;
    if (index >= 0 && index < static_cast<int>(st.candidates.size())) {
        chosen = st.candidates[index];
    } else {
        chosen = st.composingDisplay;
    }
    if (!st.readingKey.empty() && !chosen.empty()) {
        recordSelection(st.readingKey, chosen);
    }
    reset();
    return chosen;
}

std::string MozcCoreEngine::commitRawComposing() {
    MozcState st = currentState();
    std::string result = st.composingDisplay;
    reset();
    return result;
}

MozcState MozcCoreEngine::currentState() const {
    MozcState st;
    if (japaneseMode_) {
        std::string display = committedHiragana_;
        if (pendingRomaji_ == "n") {
            // Keep 'n' visible until resolved or committed
            display += pendingRomaji_;
        } else {
            display += pendingRomaji_;
        }
        std::string lookupKey = committedHiragana_;
        if (pendingRomaji_ == "n") {
            lookupKey += "ん";
        } else {
            lookupKey += pendingRomaji_;
        }
        st.composingDisplay = display;
        st.readingKey = lookupKey;
        if (!display.empty()) {
            st.candidates = buildCandidates(display, lookupKey);
        }
    } else {
        st.composingDisplay = rawEnglish_;
        st.readingKey = toLowerAscii(rawEnglish_);
        if (!rawEnglish_.empty()) {
            st.candidates = buildCandidates(rawEnglish_, st.readingKey);
        }
    }
    return st;
}

namespace {

std::vector<size_t> utf8CharOffsets(const std::string& s) {
    std::vector<size_t> offsets;
    offsets.reserve(s.size() / 2 + 2);
    size_t i = 0;
    while (i < s.size()) {
        offsets.push_back(i);
        unsigned char b = static_cast<unsigned char>(s[i]);
        size_t clen = 1;
        if ((b & 0xE0) == 0xC0) clen = 2;
        else if ((b & 0xF0) == 0xE0) clen = 3;
        else if ((b & 0xF8) == 0xF0) clen = 4;
        i += std::min(clen, s.size() - i);
    }
    offsets.push_back(s.size());
    return offsets;
}

bool isHiraganaUtf8(const std::string& s) {
    size_t i = 0;
    while (i < s.size()) {
        unsigned char b0 = static_cast<unsigned char>(s[i]);
        if (b0 < 0x80 || i + 2 >= s.size() || (b0 & 0xF0) != 0xE0) return false;
        unsigned char b1 = static_cast<unsigned char>(s[i + 1]);
        unsigned char b2 = static_cast<unsigned char>(s[i + 2]);
        uint32_t cp = ((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F);
        if (cp < 0x3041 || cp > 0x3096) return false;
        i += 3;
    }
    return !s.empty();
}

const std::unordered_map<std::string, int>& particleCostMap() {
    static const std::unordered_map<std::string, int> kParticles = {
        {"は", 200}, {"が", 200}, {"を", 200}, {"に", 200}, {"の", 200},
        {"で", 200}, {"と", 210}, {"も", 210}, {"へ", 220}, {"や", 230},
        {"か", 230}, {"ね", 240}, {"よ", 240}, {"な", 240}, {"わ", 250},
        {"さ", 260}, {"て", 220}, {"た", 220}, {"だ", 220},
        {"から", 240}, {"まで", 240}, {"より", 260}, {"けど", 250}, {"けれど", 260},
        {"ので", 240}, {"のに", 250}, {"って", 240}, {"です", 220}, {"ます", 220},
        {"ました", 230}, {"ません", 240}, {"ない", 250}, {"たい", 250},
        {"する", 260}, {"した", 250}, {"して", 250}, {"いる", 260}, {"いた", 260},
        {"ある", 260}, {"あった", 270}, {"なる", 270}, {"なった", 270},
        {"れる", 280}, {"られる", 280}, {"せる", 290}, {"させる", 290},
        {"できる", 270}, {"ください", 260}, {"ほしい", 280},
        {"かも", 280}, {"かな", 280}, {"だよ", 260}, {"だね", 260},
        {"よね", 260}, {"ですよ", 250}, {"ですね", 250}, {"ですか", 250},
        {"ますか", 250}, {"ながら", 280}, {"ばかり", 290}, {"だけ", 260},
        {"しか", 270}, {"くらい", 280}, {"ぐらい", 280}, {"など", 270},
        {"とか", 270}, {"でも", 260}, {"だけど", 270},
        {"ている", 250}, {"ていた", 250}, {"ておく", 270}, {"てみる", 270},
        {"てくる", 270}, {"ていく", 270}, {"ちゃう", 290}, {"じゃう", 290},
        {"なきゃ", 300}
    };
    return kParticles;
}

const std::unordered_set<std::string>& singleParticleSet() {
    static const std::unordered_set<std::string> kSingle = {
        "は", "が", "を", "に", "の", "で", "と", "も", "へ", "や",
        "か", "ね", "よ", "な", "わ", "さ", "て", "た", "だ"
    };
    return kSingle;
}

} // namespace

std::vector<std::string> MozcCoreEngine::buildClauseConversions(
    const std::string& key,
    size_t maxResults
) const {
    if (key.empty() || maxResults == 0) return {};
    const std::vector<size_t> off = utf8CharOffsets(key);
    const size_t nChars = off.size() - 1;
    if (nChars < 2) return {};

    struct BeamState {
        std::string text;
        int cost = 0;
    };
    constexpr size_t kBeamWidth = 10;
    constexpr int kSegPenalty = 1600;
    const auto& particles = particleCostMap();
    const auto& singleParticles = singleParticleSet();

    std::vector<std::vector<BeamState>> beams(nChars + 1);
    beams[0].push_back({"", 0});

    for (size_t i = 0; i < nChars; ++i) {
        if (beams[i].empty()) continue;

        struct Edge {
            size_t nextIdx;
            std::string word;
            int cost;
        };
        std::vector<Edge> edges;
        const size_t maxSpan = std::min<size_t>(12, nChars - i);

        // Particle & auxiliary edges (keep grammatical kana in Hiragana)
        for (size_t span = 1; span <= std::min<size_t>(4, maxSpan); ++span) {
            std::string sub = key.substr(off[i], off[i + span] - off[i]);
            auto pit = particles.find(sub);
            if (pit != particles.end()) {
                edges.push_back({i + span, sub, pit->second});
            }
        }

        // User dictionary matches at i
        for (const auto& entry : userDict_) {
            if (entry.reading.empty() || entry.word.empty()) continue;
            size_t remBytes = key.size() - off[i];
            if (entry.reading.size() <= remBytes &&
                key.compare(off[i], entry.reading.size(), entry.reading) == 0) {
                size_t endByte = off[i] + entry.reading.size();
                auto oit = std::lower_bound(off.begin() + i + 1, off.end(), endByte);
                if (oit != off.end() && *oit == endByte) {
                    size_t j = static_cast<size_t>(oit - off.begin());
                    edges.push_back({j, entry.word, 100});
                }
            }
        }

        // System Japanese lexicon matches via binary search
        if (!systemJpDict_.empty()) {
            for (size_t span = 1; span <= maxSpan; ++span) {
                std::string probe = key.substr(off[i], off[i + span] - off[i]);
                auto it = std::lower_bound(
                    systemJpDict_.begin(),
                    systemJpDict_.end(),
                    probe,
                    [](const DictEntry& e, const std::string& val) {
                        return e.reading < val;
                    }
                );
                int taken = 0;
                while (it != systemJpDict_.end() && it->reading == probe && taken < 5) {
                    int c = std::max(50, std::min(it->baseCost, 6000));
                    if (span == 1 && singleParticles.count(probe) && !isHiraganaUtf8(it->word)) {
                        c += 2400;
                    }
                    if (learningEnabled_) {
                        auto hit = historyBoost_.find(probe + "\t" + it->word);
                        if (hit != historyBoost_.end()) {
                            c -= std::min(hit->second * 300, 1500);
                        }
                    }
                    edges.push_back({i + span, it->word, c});
                    ++it;
                    ++taken;
                }
            }
        }

        // 1-char Hiragana fallback edge so lattice never dead-ends
        edges.push_back({i + 1, key.substr(off[i], off[i + 1] - off[i]), 4800});

        for (const auto& st : beams[i]) {
            for (const auto& e : edges) {
                beams[e.nextIdx].push_back({st.text + e.word, st.cost + e.cost + kSegPenalty});
            }
        }

        // Prune beam at i + 1 (not needed further ahead yet, wait until i+1 is reached?
        // Edges can jump ahead up to i + maxSpan, so prune beams[i+1] right before expanding i+1)
        if (i + 1 <= nChars && !beams[i + 1].empty()) {
            auto& nextBeam = beams[i + 1];
            std::sort(nextBeam.begin(), nextBeam.end(), [](const BeamState& a, const BeamState& b) {
                return a.cost < b.cost;
            });
            std::vector<BeamState> dedup;
            dedup.reserve(kBeamWidth);
            std::unordered_set<std::string> seenText;
            for (auto& bs : nextBeam) {
                if (seenText.insert(bs.text).second) {
                    dedup.push_back(std::move(bs));
                    if (dedup.size() >= kBeamWidth) break;
                }
            }
            nextBeam = std::move(dedup);
        }
    }

    std::vector<std::string> results;
    for (const auto& bs : beams[nChars]) {
        if (!bs.text.empty() && bs.text != key) {
            results.push_back(bs.text);
            if (results.size() >= maxResults) break;
        }
    }
    return results;
}

std::vector<std::string> MozcCoreEngine::buildMultiWordPredictions(
    const std::string& key,
    size_t maxResults
) const {
    std::vector<std::string> out;
    if (key.empty() || maxResults == 0) return out;
    const std::vector<size_t> off = utf8CharOffsets(key);
    const size_t nChars = off.size() - 1;
    if (nChars < 3) return out;

    std::unordered_set<std::string> seen;
    const size_t minSplit = (nChars > 5) ? (nChars - 5) : 1;
    for (size_t p = nChars - 1; p >= minSplit; --p) {
        std::string prefix = key.substr(0, off[p]);
        std::string tail = key.substr(off[p]);

        std::string convPrefix;
        // Try exact userDict or systemJpDict match for prefix first, else lattice conversion
        for (const auto& entry : userDict_) {
            if (entry.reading == prefix) {
                convPrefix = entry.word;
                break;
            }
        }
        if (convPrefix.empty() && !systemJpDict_.empty()) {
            auto it = std::lower_bound(
                systemJpDict_.begin(),
                systemJpDict_.end(),
                prefix,
                [](const DictEntry& e, const std::string& val) {
                    return e.reading < val;
                }
            );
            if (it != systemJpDict_.end() && it->reading == prefix) {
                convPrefix = it->word;
            }
        }
        if (convPrefix.empty() && p >= 2) {
            auto convs = buildClauseConversions(prefix, 1);
            if (!convs.empty()) convPrefix = convs[0];
        }
        if (convPrefix.empty()) continue;

        // Collect best tail completions by lowest baseCost
        struct TailCand {
            std::string word;
            int score;
        };
        std::vector<TailCand> tailCands;
        for (const auto& entry : userDict_) {
            if (startsWith(entry.reading, tail)) {
                tailCands.push_back({entry.word, -1000});
            }
        }
        if (!systemJpDict_.empty()) {
            auto it = std::lower_bound(
                systemJpDict_.begin(),
                systemJpDict_.end(),
                tail,
                [](const DictEntry& e, const std::string& val) {
                    return e.reading < val;
                }
            );
            int scanned = 0;
            while (it != systemJpDict_.end() && scanned < 2000 && startsWith(it->reading, tail)) {
                int lenDelta = static_cast<int>(it->reading.size() - tail.size());
                tailCands.push_back({it->word, it->baseCost + lenDelta * 40});
                ++it;
                ++scanned;
            }
        }
        std::sort(tailCands.begin(), tailCands.end(), [](const TailCand& a, const TailCand& b) {
            return a.score < b.score;
        });

        int addedForSplit = 0;
        for (const auto& tc : tailCands) {
            std::string combined = convPrefix + tc.word;
            if (seen.insert(combined).second) {
                out.push_back(std::move(combined));
                if (out.size() >= maxResults) return out;
                if (++addedForSplit >= 3) break;
            }
        }
    }
    return out;
}

std::vector<std::string> MozcCoreEngine::buildCandidates(
    const std::string& display,
    const std::string& key
) const {
    struct Scored {
        std::string word;
        int score;
    };
    std::vector<Scored> scored;
    std::unordered_set<std::string> seen;

    auto addCand = [&](const std::string& w, int baseScore, const std::string& rKey) {
        if (w.empty() || !seen.insert(w).second) return;
        int boost = 0;
        if (learningEnabled_) {
            auto it = historyBoost_.find(rKey + "\t" + w);
            if (it != historyBoost_.end()) {
                boost = it->second * 500;
            }
        }
        scored.push_back({w, baseScore + boost});
    };

    std::string lowerKey = toLowerAscii(key);
    bool hasExactMatch = false;

    // 1. User custom dictionary (exact + prefix match; supports both hiragana & alphanumeric/symbol readings)
    for (const auto& entry : userDict_) {
        std::string entryReadingLower = toLowerAscii(entry.reading);
        if (entry.reading == key || entryReadingLower == lowerKey) {
            hasExactMatch = true;
            addCand(entry.word, 10000, key);
        } else if (!key.empty() &&
                   (startsWith(entry.reading, key) || startsWith(entryReadingLower, lowerKey))) {
            addCand(entry.word, 8500 - static_cast<int>(entry.reading.size()), entry.reading);
        }
    }

    if (japaneseMode_) {
        // 2. Prefix history boost for previously learned conversions
        if (learningEnabled_ && !key.empty()) {
            for (const auto& kv : historyBoost_) {
                size_t tab = kv.first.find('\t');
                if (tab == std::string::npos) continue;
                std::string r = kv.first.substr(0, tab);
                std::string w = kv.first.substr(tab + 1);
                if (r == key) {
                    addCand(w, 7800, r);
                } else if (startsWith(r, key)) {
                    addCand(w, 6000 - static_cast<int>(r.size()) * 10, r);
                }
            }
        }

        // 3. System Japanese lexicon via O(log N) binary search (exact + up to 8000 prefix predictions)
        if (!key.empty() && !systemJpDict_.empty()) {
            auto it = std::lower_bound(
                systemJpDict_.begin(),
                systemJpDict_.end(),
                key,
                [](const DictEntry& e, const std::string& val) {
                    return e.reading < val;
                }
            );
            struct PrefixHit {
                std::string word;
                std::string reading;
                int score;
            };
            std::vector<PrefixHit> prefixHits;
            int scanned = 0;
            while (it != systemJpDict_.end() && scanned < 8000 && startsWith(it->reading, key)) {
                if (it->reading == key) {
                    hasExactMatch = true;
                    addCand(it->word, 7800 - std::min(it->baseCost / 2, 3500), key);
                } else {
                    int lenDelta = static_cast<int>(it->reading.size() - key.size());
                    int pScore = 5800 - std::min(it->baseCost / 2, 2500) - lenDelta * 15;
                    prefixHits.push_back({it->word, it->reading, pScore});
                }
                ++it;
                ++scanned;
            }
            std::sort(prefixHits.begin(), prefixHits.end(), [](const PrefixHit& a, const PrefixHit& b) {
                return a.score > b.score;
            });
            const size_t prefixCap = std::min<size_t>(prefixHits.size(), 24);
            for (size_t i = 0; i < prefixCap; ++i) {
                addCand(prefixHits[i].word, prefixHits[i].score, prefixHits[i].reading);
            }
        }

        // 3b. Pending-romaji consonant prefix expansion (e.g. "arigat" -> ありがとう)
        if (!pendingRomaji_.empty() && pendingRomaji_ != "n" && !systemJpDict_.empty()) {
            std::vector<std::pair<size_t, std::string>> rankedRules;
            for (const auto& rule : ROMAJI_TABLE) {
                if (startsWith(rule.romaji, pendingRomaji_)) {
                    rankedRules.push_back({std::char_traits<char>::length(rule.romaji), rule.kana});
                }
            }
            std::stable_sort(rankedRules.begin(), rankedRules.end(), [](const auto& a, const auto& b) {
                return a.first < b.first;
            });
            std::vector<std::string> kanaPrefixes;
            for (const auto& rr : rankedRules) {
                std::string kp = committedHiragana_ + rr.second;
                if (std::find(kanaPrefixes.begin(), kanaPrefixes.end(), kp) == kanaPrefixes.end()) {
                    kanaPrefixes.push_back(std::move(kp));
                    if (kanaPrefixes.size() >= 10) break;
                }
            }
            for (const auto& kp : kanaPrefixes) {
                auto it = std::lower_bound(
                    systemJpDict_.begin(),
                    systemJpDict_.end(),
                    kp,
                    [](const DictEntry& e, const std::string& val) {
                        return e.reading < val;
                    }
                );
                int scanned = 0;
                while (it != systemJpDict_.end() && scanned < 400 && startsWith(it->reading, kp)) {
                    int sc = (it->reading == kp ? 6300 : 5400) - std::min(it->baseCost / 2, 2400);
                    addCand(it->word, sc, it->reading);
                    ++it;
                    ++scanned;
                }
            }
        }

        // 4. N-best Viterbi / beam-search multi-word clause conversion (>= 2 JP chars)
        const std::vector<size_t> keyOffsets = utf8CharOffsets(key);
        const size_t keyChars = keyOffsets.size() - 1;
        if (keyChars >= 2) {
            auto clauses = buildClauseConversions(key, 8);
            int baseClauseScore = hasExactMatch ? 6600 : 7200;
            for (size_t i = 0; i < clauses.size(); ++i) {
                addCand(clauses[i], baseClauseScore - static_cast<int>(i) * 140, key);
            }
        }

        // 4b. Multi-word + tail predictive completion (e.g. きょうのて -> 今日の天気)
        if (keyChars >= 3) {
            auto multiPreds = buildMultiWordPredictions(key, 10);
            for (size_t i = 0; i < multiPreds.size(); ++i) {
                addCand(multiPreds[i], 6100 - static_cast<int>(i) * 110, key);
            }
        }

        // 5. Raw Hiragana and Katakana fallbacks
        std::string hiraFallback = (pendingRomaji_ == "n") ? (committedHiragana_ + "ん") : display;
        addCand(hiraFallback, 3000, key);
        std::string kata = hiraganaToKatakana(hiraFallback);
        if (kata != hiraFallback) {
            addCand(kata, 2500, key);
        }
    } else {
        // 2. English realtime predictive suggestions via O(log N) binary search
        addCand(display, 7500, key);
        std::string lowerDisplay = toLowerAscii(display);
        if (!lowerDisplay.empty() && !systemEnDict_.empty()) {
            auto it = std::lower_bound(
                systemEnDict_.begin(),
                systemEnDict_.end(),
                lowerDisplay,
                [](const EnDictEntry& e, const std::string& val) {
                    return e.word < val;
                }
            );
            int scanned = 0;
            while (it != systemEnDict_.end() && scanned < 200) {
                std::string wl = toLowerAscii(it->word);
                if (!startsWith(wl, lowerDisplay)) break;
                if (wl == lowerDisplay) {
                    addCand(it->word, 7000, key);
                } else {
                    addCand(it->word, 6500 - std::min(it->rank / 4, 2500) - static_cast<int>(it->word.size()) * 10, key);
                }
                ++it;
                ++scanned;
            }
        }
    }

    std::stable_sort(scored.begin(), scored.end(), [](const Scored& a, const Scored& b) {
        return a.score > b.score;
    });

    std::vector<std::string> out;
    const size_t limit = std::min<size_t>(scored.size(), 40);
    out.reserve(limit);
    for (size_t i = 0; i < limit; ++i) {
        out.push_back(scored[i].word);
    }
    return out;
}

void MozcCoreEngine::recordSelection(const std::string& reading, const std::string& word) {
    if (!learningEnabled_ || reading.empty() || word.empty()) return;
    historyBoost_[reading + "\t" + word] += 1;
    saveHistory();
}

void MozcCoreEngine::loadHistory() {
    historyBoost_.clear();
    if (historyPath_.empty()) return;
    std::ifstream ifs(historyPath_);
    if (!ifs.is_open()) return;
    std::string line;
    while (std::getline(ifs, line)) {
        size_t t1 = line.find('\t');
        if (t1 == std::string::npos) continue;
        size_t t2 = line.find('\t', t1 + 1);
        if (t2 == std::string::npos) continue;
        std::string key = line.substr(0, t2);
        int count = std::atoi(line.substr(t2 + 1).c_str());
        if (count > 0) {
            historyBoost_[key] = count;
        }
    }
}

void MozcCoreEngine::saveHistory() const {
    if (historyPath_.empty()) return;
    std::ofstream ofs(historyPath_, std::ios::trunc);
    if (!ofs.is_open()) return;
    for (const auto& kv : historyBoost_) {
        ofs << kv.first << '\t' << kv.second << '\n';
    }
}

void MozcCoreEngine::initSystemDictionaries() {
    systemJpDict_ = {
        {"あ", "あ", "名詞", 10}, {"あ", "亜", "名詞", 50},
        {"あい", "愛", "名詞", 10}, {"あい", "相", "名詞", 20}, {"あいさつ", "挨拶", "名詞", 10},
        {"あした", "明日", "名詞", 10}, {"ありがとう", "ありがとう", "名詞", 10}, {"ありがとう", "有り難う", "名詞", 30},
        {"ありがとうございます", "ありがとうございます", "名詞", 5},
        {"いい", "良い", "形容詞", 10}, {"いえ", "家", "名詞", 10},
        {"いく", "行く", "動詞", 10}, {"いま", "今", "名詞", 10},
        {"いりあむ", "IRIAM", "固有名詞", 5},
        {"うえ", "上", "名詞", 10}, {"うた", "歌", "名詞", 10},
        {"えがお", "笑顔", "名詞", 10}, {"えいご", "英語", "名詞", 10},
        {"おうえん", "応援", "名詞", 10}, {"おはよう", "おはよう", "感動詞", 10}, {"おはようございます", "おはようございます", "感動詞", 5},
        {"おつかれ", "お疲れ", "名詞", 10}, {"おつかれさま", "お疲れ様", "名詞", 10},
        {"おねがい", "お願い", "名詞", 10}, {"おやすみ", "おやすみ", "感動詞", 10},
        {"かいぎょう", "改行", "名詞", 10}, {"かお", "顔", "名詞", 10},
        {"き", "気", "名詞", 10}, {"き", "木", "名詞", 20},
        {"きょう", "今日", "名詞", 10}, {"きょう", "京", "名詞", 30},
        {"きのう", "昨日", "名詞", 10}, {"きもち", "気持ち", "名詞", 10},
        {"くうはく", "空白", "名詞", 10}, {"くる", "来る", "動詞", 10},
        {"けいりょう", "軽量", "名詞", 10}, {"げんき", "元気", "名詞", 10},
        {"こえ", "声", "名詞", 10}, {"ここ", "ここ", "代名詞", 10}, {"こめんと", "コメント", "名詞", 10},
        {"こんちは", "こんにちは", "感動詞", 10}, {"こんにちは", "こんにちは", "感動詞", 5}, {"こんばんは", "こんばんは", "感動詞", 5},
        {"さいこう", "最高", "名詞", 10}, {"さん", "さん", "接尾", 10},
        {"しごと", "仕事", "名詞", 10}, {"した", "下", "名詞", 10}, {"じかん", "時間", "名詞", 10},
        {"すうじ", "数字", "名詞", 10}, {"すき", "好き", "名詞", 10}, {"すごい", "凄い", "形容詞", 10},
        {"せかい", "世界", "名詞", 10}, {"せってい", "設定", "名詞", 10},
        {"そう", "そう", "副詞", 10}, {"そら", "空", "名詞", 10},
        {"たいへん", "大変", "名詞", 10}, {"たのしい", "楽しい", "形容詞", 10},
        {"ちから", "力", "名詞", 10}, {"ちゃん", "ちゃん", "接尾", 10},
        {"つぎ", "次", "名詞", 10}, {"つかう", "使う", "動詞", 10},
        {"てすと", "テスト", "名詞", 10}, {"てんき", "天気", "名詞", 10},
        {"ともだち", "友達", "名詞", 10}, {"とても", "とても", "副詞", 10},
        {"なまえ", "名前", "名詞", 10}, {"なに", "何", "代名詞", 10},
        {"にほん", "日本", "固有名詞", 10}, {"にほんご", "日本語", "名詞", 10},
        {"ねこ", "猫", "名詞", 10}, {"ねる", "寝る", "動詞", 10},
        {"はい", "はい", "感動詞", 10}, {"はいしん", "配信", "名詞", 10}, {"はじめる", "始める", "動詞", 10},
        {"はつみ", "初見", "名詞", 20}, {"しょけん", "初見", "名詞", 10},
        {"ひと", "人", "名詞", 10}, {"ひだり", "左", "名詞", 10},
        {"ふぁいと", "ファイト", "名詞", 10}, {"ふつう", "普通", "名詞", 10},
        {"へんかん", "変換", "名詞", 10}, {"ほし", "星", "名詞", 10},
        {"まいにち", "毎日", "名詞", 10}, {"また", "また", "副詞", 10},
        {"みぎ", "右", "名詞", 10}, {"みんな", "みんな", "代名詞", 10},
        {"むり", "無理", "名詞", 10}, {"めも", "メモ", "名詞", 10},
        {"もじ", "文字", "名詞", 10}, {"もと", "元", "名詞", 10},
        {"やめる", "やめる", "動詞", 10}, {"やる", "やる", "動詞", 10},
        {"ゆめ", "夢", "名詞", 10}, {"ようこそ", "ようこそ", "感動詞", 10},
        {"らいばー", "ライバー", "名詞", 10}, {"らく", "楽", "名詞", 10},
        {"りゅう", "理由", "名詞", 10}, {"れんしゅう", "練習", "名詞", 10},
        {"わこつ", "わこつ", "感動詞", 10}, {"わたし", "私", "代名詞", 10},
        {"たてがき", "縦書き", "名詞", 10}, {"よこがき", "横書き", "名詞", 10},
        {"おし", "推し", "名詞", 10}, {"おしまーく", "推しマーク", "名詞", 10},
        {"きーぼーど", "キーボード", "名詞", 10}, {"にゅうりょく", "入力", "名詞", 10}
    };

    std::vector<std::string> defaultEn = {
        "about", "after", "again", "also", "always", "and", "another", "antigravity",
        "any", "app", "are", "around", "back", "because", "been", "before", "best",
        "better", "between", "both", "but", "call", "came", "can", "change", "chat",
        "check", "code", "come", "could", "custom", "data", "day", "delete", "design",
        "dictionary", "different", "does", "done", "down", "each", "edit", "email",
        "emoji", "enable", "end", "english", "enter", "even", "every", "example",
        "fast", "file", "find", "first", "follow", "for", "format", "from", "full",
        "game", "get", "give", "good", "great", "grid", "group", "had", "has", "have",
        "hello", "help", "her", "here", "high", "home", "how", "icon", "image", "ime",
        "import", "input", "into", "iriam", "just", "keep", "key", "keyboard", "know",
        "language", "large", "last", "layout", "learn", "left", "letter", "life", "light",
        "like", "line", "list", "little", "live", "long", "look", "love", "made", "make",
        "many", "may", "message", "mode", "more", "most", "much", "music", "must", "name",
        "need", "never", "new", "next", "nice", "night", "normal", "not", "now", "number",
        "off", "often", "old", "one", "only", "open", "order", "other", "our", "out",
        "over", "own", "page", "part", "password", "people", "place", "play", "please",
        "pool", "preset", "quick", "random", "read", "ready", "really", "right", "room",
        "run", "same", "save", "say", "search", "see", "select", "send", "service", "set",
        "setting", "settings", "she", "should", "show", "side", "simple", "since", "small",
        "some", "something", "sound", "space", "special", "start", "state", "still", "stop",
        "stream", "string", "such", "support", "switch", "system", "take", "tell", "test",
        "text", "than", "thank", "thanks", "that", "the", "their", "them", "then", "there",
        "these", "they", "thing", "think", "this", "those", "three", "through", "time",
        "today", "together", "too", "tool", "tools", "top", "touch", "try", "turn", "two",
        "under", "undo", "unicode", "update", "use", "used", "user", "using", "vertical",
        "very", "video", "view", "want", "was", "way", "well", "were", "what", "when",
        "where", "which", "while", "who", "why", "will", "with", "word", "work", "world",
        "would", "write", "year", "yes", "you", "your", "youtube", "zero"
    };
    systemEnDict_.clear();
    systemEnDict_.reserve(defaultEn.size());
    for (size_t i = 0; i < defaultEn.size(); ++i) {
        systemEnDict_.push_back({defaultEn[i], static_cast<int>(i + 1)});
    }
    sortSystemDictionaries();
}

} // namespace antigravity::mozc
