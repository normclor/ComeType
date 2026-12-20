#include "mozc_core_engine.h"

#include <zlib.h>
#include <algorithm>
#include <cctype>
#include <cstdlib>
#include <ctime>
#include <fstream>
#include <queue>
#include <sstream>
#include <unordered_set>

namespace antigravity::mozc {

namespace {

struct RomajiRule {
    const char* romaji;
    const char* kana;
};

const RomajiRule ROMAJI_TABLE[] = {
    // 4-char
    {"ltsu", "っ"}, {"xtsu", "っ"},
    // 3-char yoon, small kana & Gboard extended sequences
    {"kya", "きゃ"}, {"kyu", "きゅ"}, {"kyo", "きょ"},
    {"kwa", "くぁ"}, {"gwa", "ぐぁ"},
    {"gya", "ぎゃ"}, {"gyu", "ぎゅ"}, {"gyo", "ぎょ"},
    {"sha", "しゃ"}, {"shi", "し"},   {"shu", "しゅ"}, {"she", "しぇ"}, {"sho", "しょ"},
    {"sya", "しゃ"}, {"syi", "しぃ"}, {"syu", "しゅ"}, {"sye", "しぇ"}, {"syo", "しょ"},
    {"jya", "じゃ"}, {"jyi", "じぃ"}, {"jyu", "じゅ"}, {"jye", "じぇ"}, {"jyo", "じょ"},
    {"zya", "じゃ"}, {"zyi", "じぃ"}, {"zyu", "じゅ"}, {"zye", "じぇ"}, {"zyo", "じょ"},
    {"cha", "ちゃ"}, {"chi", "ち"},   {"chu", "ちゅ"}, {"che", "ちぇ"}, {"cho", "ちょ"},
    {"tya", "ちゃ"}, {"tyi", "ちぃ"}, {"tyu", "ちゅ"}, {"tye", "ちぇ"}, {"tyo", "ちょ"},
    {"cya", "ちゃ"}, {"cyi", "ちぃ"}, {"cyu", "ちゅ"}, {"cye", "ちぇ"}, {"cyo", "ちょ"},
    {"tsu", "つ"},   {"tsa", "つぁ"}, {"tsi", "つぃ"}, {"tse", "つぇ"}, {"tso", "つぉ"},
    {"dya", "ぢゃ"}, {"dyi", "ぢぃ"}, {"dyu", "ぢゅ"}, {"dye", "ぢぇ"}, {"dyo", "ぢょ"},
    {"dzu", "づ"},
    {"nya", "にゃ"}, {"nyi", "にぃ"}, {"nyu", "にゅ"}, {"nye", "にぇ"}, {"nyo", "にょ"},
    {"hya", "ひゃ"}, {"hyi", "ひぃ"}, {"hyu", "ひゅ"}, {"hye", "ひぇ"}, {"hyo", "ひょ"},
    {"fya", "ふゃ"}, {"fyu", "ふゅ"}, {"fyo", "ふょ"},
    {"bya", "びゃ"}, {"byi", "びぃ"}, {"byu", "びゅ"}, {"bye", "びぇ"}, {"byo", "びょ"},
    {"pya", "ぴゃ"}, {"pyi", "ぴぃ"}, {"pyu", "ぴゅ"}, {"pye", "ぴぇ"}, {"pyo", "ぴょ"},
    {"mya", "みゃ"}, {"myi", "みぃ"}, {"myu", "みゅ"}, {"mye", "みぇ"}, {"myo", "みょ"},
    {"rya", "りゃ"}, {"ryi", "りぃ"}, {"ryu", "りゅ"}, {"rye", "りぇ"}, {"ryo", "りょ"},
    {"tha", "てゃ"}, {"thi", "てぃ"}, {"thu", "てゅ"}, {"the", "てぇ"}, {"tho", "てょ"},
    {"dha", "でゃ"}, {"dhi", "でぃ"}, {"dhu", "でゅ"}, {"dhe", "でぇ"}, {"dho", "でょ"},
    {"vya", "ゔゃ"}, {"vyu", "ゔゅ"}, {"vyo", "ゔょ"},
    {"xya", "ゃ"}, {"xyu", "ゅ"}, {"xyo", "ょ"},
    {"lya", "ゃ"}, {"lyu", "ゅ"}, {"lyo", "ょ"},
    {"xwa", "ゎ"}, {"lwa", "ゎ"},
    {"xka", "ヵ"}, {"lka", "ヵ"}, {"xke", "ヶ"}, {"lke", "ヶ"},
    {"xtu", "っ"}, {"ltu", "っ"},
    // 2-char
    {"ka", "か"}, {"ki", "き"}, {"ku", "く"}, {"ke", "け"}, {"ko", "こ"},
    {"ga", "が"}, {"gi", "ぎ"}, {"gu", "ぐ"}, {"ge", "げ"}, {"go", "ご"},
    {"sa", "さ"}, {"si", "し"}, {"su", "す"}, {"se", "せ"}, {"so", "そ"},
    {"za", "ざ"}, {"zi", "じ"}, {"zu", "ず"}, {"ze", "ぜ"}, {"zo", "ぞ"},
    {"ja", "じゃ"}, {"ji", "じ"}, {"ju", "じゅ"}, {"je", "じぇ"}, {"jo", "じょ"},
    {"ta", "た"}, {"ti", "ち"}, {"tu", "つ"}, {"te", "て"}, {"to", "と"},
    {"da", "だ"}, {"di", "ぢ"}, {"du", "づ"}, {"de", "で"}, {"do", "ど"},
    {"na", "な"}, {"ni", "に"}, {"nu", "ぬ"}, {"ne", "ね"}, {"no", "の"},
    {"nn", "ん"}, {"n'", "ん"}, {"xn", "ん"},
    {"ha", "は"}, {"hi", "ひ"}, {"hu", "ふ"}, {"he", "へ"}, {"ho", "ほ"},
    {"fa", "ふぁ"}, {"fi", "ふぃ"}, {"fu", "ふ"}, {"fe", "ふぇ"}, {"fo", "ふぉ"},
    {"ba", "ば"}, {"bi", "び"}, {"bu", "ぶ"}, {"be", "べ"}, {"bo", "ぼ"},
    {"pa", "ぱ"}, {"pi", "ぴ"}, {"pu", "ぷ"}, {"pe", "ぺ"}, {"po", "ぽ"},
    {"ma", "ま"}, {"mi", "み"}, {"mu", "む"}, {"me", "め"}, {"mo", "も"},
    {"ya", "や"}, {"yi", "い"}, {"yu", "ゆ"}, {"ye", "いぇ"}, {"yo", "よ"},
    {"ra", "ら"}, {"ri", "り"}, {"ru", "る"}, {"re", "れ"}, {"ro", "ろ"},
    {"wa", "わ"}, {"wi", "うぃ"}, {"wu", "う"}, {"we", "うぇ"}, {"wo", "を"},
    {"va", "ゔぁ"}, {"vi", "ゔぃ"}, {"vu", "ゔ"}, {"ve", "ゔぇ"}, {"vo", "ゔぉ"},
    {"qa", "くぁ"}, {"qi", "くぃ"}, {"qu", "く"}, {"qe", "くぇ"}, {"qo", "くぉ"},
    {"xa", "ぁ"}, {"xi", "ぃ"}, {"xu", "ぅ"}, {"xe", "ぇ"}, {"xo", "ぉ"},
    {"la", "ぁ"}, {"li", "ぃ"}, {"lu", "ぅ"}, {"le", "ぇ"}, {"lo", "ぉ"},
    // 1-char
    {"a", "あ"}, {"i", "い"}, {"u", "う"}, {"e", "え"}, {"o", "お"},
    {"-", "ー"}, {",", "、"}, {".", "。"}, {"[", "「"}, {"]", "」"}, {"/", "・"}, {"~", "〜"}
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

std::string toUpperAscii(const std::string& s) {
    std::string out = s;
    for (char& c : out) {
        c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
    }
    return out;
}

std::string applyEnglishCasing(const std::string& dictWord, const std::string& userDisplay) {
    bool hasIntrinsicUpper = false;
    for (char c : dictWord) {
        if (c >= 'A' && c <= 'Z') {
            hasIntrinsicUpper = true;
            break;
        }
    }
    bool hasAsciiLetter = false;
    bool hasLower = false;
    for (char c : userDisplay) {
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) hasAsciiLetter = true;
        if (c >= 'a' && c <= 'z') hasLower = true;
    }
    const bool allUpper = userDisplay.size() >= 2 && hasAsciiLetter && !hasLower;
    const bool firstUpper = !userDisplay.empty() && userDisplay[0] >= 'A' && userDisplay[0] <= 'Z' && !allUpper;

    if (allUpper) return toUpperAscii(dictWord);
    if (hasIntrinsicUpper) return dictWord;
    if (firstUpper) {
        std::string out = dictWord;
        for (char& c : out) {
            if (c >= 'a' && c <= 'z') {
                c = static_cast<char>(c - 'a' + 'A');
                break;
            }
            if (c >= 'A' && c <= 'Z') break;
        }
        return out;
    }
    return dictWord;
}

bool isDamerauDist1(const std::string& a, const std::string& b) {
    const size_t la = a.size();
    const size_t lb = b.size();
    if (la == lb) {
        if (a == b) return false;
        size_t i = 0;
        while (i < la && a[i] == b[i]) ++i;
        if (a.compare(i + 1, std::string::npos, b, i + 1, std::string::npos) == 0) return true;
        return (i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] &&
                a.compare(i + 2, std::string::npos, b, i + 2, std::string::npos) == 0);
    }
    if (la + 1 == lb) {
        size_t i = 0;
        while (i < la && a[i] == b[i]) ++i;
        return a.compare(i, std::string::npos, b, i + 1, std::string::npos) == 0;
    }
    if (la == lb + 1) {
        size_t i = 0;
        while (i < lb && a[i] == b[i]) ++i;
        return a.compare(i + 1, std::string::npos, b, i, std::string::npos) == 0;
    }
    return false;
}

const char* qwertyNeighbors(char c) {
    switch (c) {
        case 'a': return "qwsz";
        case 'b': return "vghn";
        case 'c': return "xdfv";
        case 'd': return "serfcx";
        case 'e': return "wsdr";
        case 'f': return "drtgvc";
        case 'g': return "ftyhbv";
        case 'h': return "gyujnb";
        case 'i': return "ujko";
        case 'j': return "huikmn";
        case 'k': return "jiolm";
        case 'l': return "kop";
        case 'm': return "njk";
        case 'n': return "bhjm";
        case 'o': return "iklp";
        case 'p': return "ol";
        case 'q': return "wa";
        case 'r': return "edft";
        case 's': return "awedxz";
        case 't': return "rfgy";
        case 'u': return "yhji";
        case 'v': return "cfgb";
        case 'w': return "qase";
        case 'x': return "zsdc";
        case 'y': return "tghu";
        case 'z': return "asx";
        default: return "";
    }
}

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

bool inflateZlib(const uint8_t* src, size_t srcLen, std::vector<uint8_t>& out) {
    if (!src || srcLen == 0) return false;
    uLongf cap = static_cast<uLongf>(std::max<size_t>(srcLen * 4, 65536));
    constexpr uLongf kMaxCap = 32u * 1024u * 1024u;
    while (cap <= kMaxCap) {
        out.resize(cap);
        uLongf destLen = cap;
        int rc = uncompress(out.data(), &destLen, src, static_cast<uLong>(srcLen));
        if (rc == Z_OK) {
            out.resize(destLen);
            return true;
        }
        if (rc != Z_BUF_ERROR) {
            return false;
        }
        cap *= 2;
    }
    return false;
}

struct BinReader {
    const uint8_t* data;
    size_t size;
    size_t pos = 0;

    bool has(size_t n) const { return pos + n <= size; }
    uint8_t u8() { return has(1) ? data[pos++] : 0; }
    uint16_t u16() {
        if (!has(2)) return 0;
        uint16_t v = static_cast<uint16_t>(data[pos]) | (static_cast<uint16_t>(data[pos + 1]) << 8);
        pos += 2;
        return v;
    }
    int16_t i16() { return static_cast<int16_t>(u16()); }
    uint32_t u32() {
        if (!has(4)) return 0;
        uint32_t v = static_cast<uint32_t>(data[pos]) |
                     (static_cast<uint32_t>(data[pos + 1]) << 8) |
                     (static_cast<uint32_t>(data[pos + 2]) << 16) |
                     (static_cast<uint32_t>(data[pos + 3]) << 24);
        pos += 4;
        return v;
    }
    std::string str(size_t n) {
        if (!has(n)) {
            pos = size;
            return "";
        }
        std::string s(reinterpret_cast<const char*>(data + pos), n);
        pos += n;
        return s;
    }
};

} // namespace

MozcCoreEngine::MozcCoreEngine() {
    initDefaultLexicon();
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
    bigramBoost_.clear();
    lastCommittedWord_.clear();
    if (!historyPath_.empty()) {
        std::ofstream ofs(historyPath_, std::ios::trunc);
    }
}

void MozcCoreEngine::removeHistoryEntry(const std::string& reading, const std::string& word) {
    if (word.empty()) return;
    bool changed = false;
    if (!reading.empty()) {
        changed = (historyBoost_.erase(reading + "\t" + word) > 0) || changed;
    } else {
        for (auto it = historyBoost_.begin(); it != historyBoost_.end(); ) {
            const std::string suffix = "\t" + word;
            if (it->first.size() >= suffix.size() &&
                it->first.compare(it->first.size() - suffix.size(), suffix.size(), suffix) == 0) {
                it = historyBoost_.erase(it);
                changed = true;
            } else {
                ++it;
            }
        }
    }
    const std::string bSuffix = "\t" + word;
    for (auto it = bigramBoost_.begin(); it != bigramBoost_.end(); ) {
        if (it->first.size() >= bSuffix.size() &&
            it->first.compare(it->first.size() - bSuffix.size(), bSuffix.size(), bSuffix) == 0) {
            it = bigramBoost_.erase(it);
            changed = true;
        } else {
            ++it;
        }
    }
    if (changed) saveHistory();
}

void MozcCoreEngine::reloadUserDictionary(const std::vector<DictEntry>& entries) {
    userDict_ = entries;
}

int MozcCoreEngine::getConnCost(uint16_t rid, uint16_t lid) const {
    if (connN_ == 0 || rid >= connN_ || lid >= connN_) {
        return (rid == 0 || lid == 0) ? 1500 : 3000;
    }
    if (rid == 0) return bosRow_[lid];
    if (lid == 0) return eosCol_[rid];
    const size_t idx = static_cast<size_t>(rowMap_[rid]) * connC_ + colMap_[lid];
    const uint8_t q = connTable_[idx];
    if (q < 240) return static_cast<int>(q) * 32;
    return 7680 + static_cast<int>(q - 240) * 512;
}

int MozcCoreEngine::findReadingGroup(const std::string& reading) const {
    auto it = std::lower_bound(
        groups_.begin(),
        groups_.end(),
        reading,
        [](const ReadingGroup& g, const std::string& val) {
            return g.reading < val;
        }
    );
    if (it != groups_.end() && it->reading == reading) {
        return static_cast<int>(it - groups_.begin());
    }
    return -1;
}

int MozcCoreEngine::findFirstPrefixGroup(const std::string& prefix) const {
    auto it = std::lower_bound(
        groups_.begin(),
        groups_.end(),
        prefix,
        [](const ReadingGroup& g, const std::string& val) {
            return g.reading < val;
        }
    );
    if (it != groups_.end() && startsWith(it->reading, prefix)) {
        return static_cast<int>(it - groups_.begin());
    }
    return -1;
}

int MozcCoreEngine::findFirstEnWithPrefix(const std::string& lowerPrefix) const {
    auto it = std::lower_bound(
        systemEnDict_.begin(),
        systemEnDict_.end(),
        lowerPrefix,
        [](const EnDictEntry& e, const std::string& val) {
            return e.lowerWord < val;
        }
    );
    if (it != systemEnDict_.end() && startsWith(it->lowerWord, lowerPrefix)) {
        return static_cast<int>(it - systemEnDict_.begin());
    }
    return -1;
}

void MozcCoreEngine::loadEnTsv(const std::string& enTsv) {
    if (enTsv.empty()) return;
    std::unordered_set<std::string> existingEn;
    existingEn.reserve(systemEnDict_.size() + 16384);
    for (const auto& e : systemEnDict_) {
        existingEn.insert(e.lowerWord);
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
        std::string lw = toLowerAscii(word);
        if (existingEn.insert(lw).second) {
            systemEnDict_.push_back({std::move(word), std::move(lw), rank});
        }
    }
    std::sort(systemEnDict_.begin(), systemEnDict_.end(), [](const EnDictEntry& a, const EnDictEntry& b) {
        if (a.lowerWord != b.lowerWord) return a.lowerWord < b.lowerWord;
        return a.rank < b.rank;
    });
}

void MozcCoreEngine::loadExtraTsvFiles(
    std::unordered_map<std::string, std::vector<LexEntry>>& tempMap,
    const std::vector<std::string>& extraJpFilePaths
) {
    size_t totalCount = 0;
    for (const auto& kv : tempMap) totalCount += kv.second.size();

    for (const auto& path : extraJpFilePaths) {
        if (path.empty() || totalCount >= MAX_SYSTEM_JP_ENTRIES) continue;
        std::ifstream ifs(path);
        if (!ifs.is_open()) continue;
        std::string line;
        while (std::getline(ifs, line)) {
            if (totalCount >= MAX_SYSTEM_JP_ENTRIES) break;
            if (!line.empty() && line.back() == '\r') line.pop_back();
            if (line.empty() || line[0] == '#') continue;
            size_t t1 = line.find('\t');
            if (t1 == std::string::npos) continue;
            size_t t2 = line.find('\t', t1 + 1);
            std::string reading = line.substr(0, t1);
            std::string word;
            int cost = 3500;
            if (t2 == std::string::npos) {
                word = line.substr(t1 + 1);
            } else {
                word = line.substr(t1 + 1, t2 - t1 - 1);
                cost = std::atoi(line.substr(t2 + 1).c_str());
            }
            if (reading.empty() || word.empty()) continue;
            auto& bucket = tempMap[reading];
            bool dup = false;
            for (const auto& ex : bucket) {
                if (ex.surface == word) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                int clampedCost = std::max(-32768, std::min(32767, cost));
                bucket.push_back({properNounLid_, properNounLid_, static_cast<int16_t>(clampedCost), std::move(word)});
                ++totalCount;
            }
        }
    }
}

void MozcCoreEngine::finalizeLexiconFromMap(std::unordered_map<std::string, std::vector<LexEntry>>& tempMap) {
    std::vector<std::string> keys;
    keys.reserve(tempMap.size());
    for (const auto& kv : tempMap) keys.push_back(kv.first);
    std::sort(keys.begin(), keys.end());

    groups_.clear();
    lexEntries_.clear();
    groups_.reserve(keys.size());

    uint32_t offset = 0;
    for (const auto& r : keys) {
        auto& vec = tempMap[r];
        std::sort(vec.begin(), vec.end(), [](const LexEntry& a, const LexEntry& b) {
            if (a.cost != b.cost) return a.cost < b.cost;
            return a.surface < b.surface;
        });
        uint16_t cnt = static_cast<uint16_t>(std::min<size_t>(vec.size(), 32));
        groups_.push_back({r, offset, cnt});
        for (uint16_t i = 0; i < cnt; ++i) {
            lexEntries_.push_back(std::move(vec[i]));
        }
        offset += cnt;
    }
}

bool MozcCoreEngine::loadBinaryAssets(
    const uint8_t* lexZ, size_t lexZSize,
    const uint8_t* connZ, size_t connZSize,
    const uint8_t* auxZ, size_t auxZSize,
    const std::string& enTsv,
    const std::vector<std::string>& extraJpFilePaths
) {
    std::vector<uint8_t> connRaw, lexRaw, auxRaw;
    if (!inflateZlib(connZ, connZSize, connRaw) ||
        !inflateZlib(lexZ, lexZSize, lexRaw) ||
        !inflateZlib(auxZ, auxZSize, auxRaw)) {
        return false;
    }

    // 1. Parse MCON
    {
        BinReader rd{connRaw.data(), connRaw.size(), 0};
        if (rd.str(4) != "MCON") return false;
        connN_ = rd.u16();
        connR_ = rd.u16();
        connC_ = rd.u16();
        rowMap_.resize(connN_);
        colMap_.resize(connN_);
        bosRow_.resize(connN_);
        eosCol_.resize(connN_);
        for (uint16_t i = 0; i < connN_; ++i) rowMap_[i] = rd.u16();
        for (uint16_t i = 0; i < connN_; ++i) colMap_[i] = rd.u16();
        for (uint16_t i = 0; i < connN_; ++i) bosRow_[i] = rd.i16();
        for (uint16_t i = 0; i < connN_; ++i) eosCol_[i] = rd.i16();
        size_t tableSize = static_cast<size_t>(connR_) * connC_;
        if (!rd.has(tableSize)) return false;
        connTable_.assign(connRaw.data() + rd.pos, connRaw.data() + rd.pos + tableSize);
    }

    // 2. Parse MAUX
    {
        BinReader rd{auxRaw.data(), auxRaw.size(), 0};
        if (rd.str(4) != "MAUX") return false;
        nounLid_ = rd.u16();
        properNounLid_ = rd.u16();
        symbolLid_ = rd.u16();

        uint16_t sahenCnt = rd.u16();
        sahenIds_.clear();
        for (uint16_t i = 0; i < sahenCnt; ++i) sahenIds_.insert(rd.u16());

        uint16_t sufCnt = rd.u16();
        suffixes_.clear();
        suffixes_.reserve(sufCnt);
        for (uint16_t i = 0; i < sufCnt; ++i) {
            uint8_t rLen = rd.u8();
            std::string r = rd.str(rLen);
            uint16_t lid = rd.u16();
            uint16_t rid = rd.u16();
            int16_t cost = rd.i16();
            uint8_t sLen = rd.u8();
            std::string s = rd.str(sLen);
            suffixes_.push_back({std::move(r), lid, rid, cost, std::move(s)});
        }

        uint16_t rcCnt = rd.u16();
        readingCorrections_.clear();
        readingCorrections_.reserve(rcCnt);
        for (uint16_t i = 0; i < rcCnt; ++i) {
            uint8_t eb = rd.u8();
            std::string er = rd.str(eb);
            uint8_t cb = rd.u8();
            std::string cr = rd.str(cb);
            uint8_t wb = rd.u8();
            std::string w = rd.str(wb);
            readingCorrections_.push_back({std::move(er), std::move(cr), std::move(w)});
        }

        uint16_t skCnt = rd.u16();
        singleKanji_.clear();
        singleKanji_.reserve(skCnt);
        for (uint16_t i = 0; i < skCnt; ++i) {
            uint8_t rb = rd.u8();
            std::string r = rd.str(rb);
            uint16_t kb = rd.u16();
            std::string k = rd.str(kb);
            singleKanji_[std::move(r)] = std::move(k);
        }

        uint16_t zqCnt = rd.u16();
        zeroQueryMap_.clear();
        zeroQueryMap_.reserve(zqCnt);
        for (uint16_t i = 0; i < zqCnt; ++i) {
            uint8_t kb = rd.u8();
            std::string k = rd.str(kb);
            uint8_t vCnt = rd.u8();
            std::vector<std::string> vals;
            vals.reserve(vCnt);
            for (uint8_t j = 0; j < vCnt; ++j) {
                uint8_t vb = rd.u8();
                vals.push_back(rd.str(vb));
            }
            zeroQueryMap_[std::move(k)] = std::move(vals);
        }

        uint16_t colCnt = rd.u16();
        collocations_.clear();
        collocations_.reserve(colCnt);
        for (uint16_t i = 0; i < colCnt; ++i) {
            uint8_t pb = rd.u8();
            std::string p = rd.str(pb);
            uint8_t nb = rd.u8();
            std::string n = rd.str(nb);
            int16_t bonus = rd.i16();
            collocations_[p + "\t" + n] = bonus;
        }
        if (rd.has(4)) {
            uint32_t enCnt = rd.u32();
            systemEnDict_.clear();
            systemEnDict_.reserve(enCnt);
            for (uint32_t i = 0; i < enCnt && rd.has(3); ++i) {
                uint16_t rank = rd.u16();
                uint8_t wb = rd.u8();
                std::string w = rd.str(wb);
                if (!w.empty()) {
                    std::string lw = toLowerAscii(w);
                    systemEnDict_.push_back({std::move(w), std::move(lw), static_cast<int>(rank)});
                }
            }
            std::sort(systemEnDict_.begin(), systemEnDict_.end(), [](const EnDictEntry& a, const EnDictEntry& b) {
                if (a.lowerWord != b.lowerWord) return a.lowerWord < b.lowerWord;
                return a.rank < b.rank;
            });
        }
    }

    // 3. Parse MLEX
    {
        BinReader rd{lexRaw.data(), lexRaw.size(), 0};
        if (rd.str(4) != "MLEX") return false;
        uint32_t numGroups = rd.u32();
        uint32_t numEntries = rd.u32();

        if (extraJpFilePaths.empty()) {
            groups_.clear();
            lexEntries_.clear();
            groups_.reserve(numGroups);
            lexEntries_.reserve(numEntries);
            uint32_t offset = 0;
            for (uint32_t g = 0; g < numGroups; ++g) {
                uint8_t rLen = rd.u8();
                uint8_t cnt = rd.u8();
                std::string reading = rd.str(rLen);
                groups_.push_back({std::move(reading), offset, cnt});
                for (uint8_t i = 0; i < cnt; ++i) {
                    uint16_t lid = rd.u16();
                    uint16_t rid = rd.u16();
                    int16_t cost = rd.i16();
                    uint8_t sLen = rd.u8();
                    std::string surf = rd.str(sLen);
                    lexEntries_.push_back({lid, rid, cost, std::move(surf)});
                }
                offset += cnt;
            }
        } else {
            std::unordered_map<std::string, std::vector<LexEntry>> tempMap;
            tempMap.reserve(numGroups + 16384);
            for (uint32_t g = 0; g < numGroups; ++g) {
                uint8_t rLen = rd.u8();
                uint8_t cnt = rd.u8();
                std::string reading = rd.str(rLen);
                auto& bucket = tempMap[std::move(reading)];
                bucket.reserve(cnt);
                for (uint8_t i = 0; i < cnt; ++i) {
                    uint16_t lid = rd.u16();
                    uint16_t rid = rd.u16();
                    int16_t cost = rd.i16();
                    uint8_t sLen = rd.u8();
                    std::string surf = rd.str(sLen);
                    bucket.push_back({lid, rid, cost, std::move(surf)});
                }
            }
            loadExtraTsvFiles(tempMap, extraJpFilePaths);
            finalizeLexiconFromMap(tempMap);
        }
    }

    if (systemEnDict_.empty()) {
        initDefaultLexicon();
    }
    loadEnTsv(enTsv);
    return true;
}

void MozcCoreEngine::loadSystemDictionaries(const std::string& jpTsv, const std::string& enTsv) {
    loadSystemDictionariesFromFiles(jpTsv, enTsv, {});
}

void MozcCoreEngine::loadSystemDictionariesFromFiles(
    const std::string& baseJpTsv,
    const std::string& enTsv,
    const std::vector<std::string>& extraJpFilePaths
) {
    connN_ = 0;
    std::unordered_map<std::string, std::vector<LexEntry>> tempMap;
    auto parseLine = [&](const std::string& rawLine) {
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
        tempMap[reading].push_back({nounLid_, nounLid_, static_cast<int16_t>(std::max(-32768, std::min(32767, cost))), std::move(word)});
    };

    if (!baseJpTsv.empty()) {
        std::istringstream iss(baseJpTsv);
        std::string line;
        while (std::getline(iss, line)) parseLine(line);
    }
    loadExtraTsvFiles(tempMap, extraJpFilePaths);
    finalizeLexiconFromMap(tempMap);
    loadEnTsv(enTsv);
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

std::string MozcCoreEngine::hiraganaToHalfKatakana(const std::string& utf8) {
    static const char* kHalfMap[] = {
        "ｧ","ｱ","ｨ","ｲ","ｩ","ｳ","ｪ","ｴ","ｫ","ｵ",
        "ｶ","ｶﾞ","ｷ","ｷﾞ","ｸ","ｸﾞ","ｹ","ｹﾞ","ｺ","ｺﾞ",
        "ｻ","ｻﾞ","ｼ","ｼﾞ","ｽ","ｽﾞ","ｾ","ｾﾞ","ｿ","ｿﾞ",
        "ﾀ","ﾀﾞ","ﾁ","ﾁﾞ","ｯ","ﾂ","ﾂﾞ","ﾃ","ﾃﾞ","ﾄ","ﾄﾞ",
        "ﾅ","ﾆ","ﾇ","ﾈ","ﾉ",
        "ﾊ","ﾊﾞ","ﾊﾟ","ﾋ","ﾋﾞ","ﾋﾟ","ﾌ","ﾌﾞ","ﾌﾟ","ﾍ","ﾍﾞ","ﾍﾟ","ﾎ","ﾎﾞ","ﾎﾟ",
        "ﾏ","ﾐ","ﾑ","ﾒ","ﾓ",
        "ｬ","ﾔ","ｭ","ﾕ","ｮ","ﾖ",
        "ﾗ","ﾘ","ﾙ","ﾚ","ﾛ",
        "ﾜ","ﾜ","ｲ","ｴ","ｦ","ﾝ",
        "ｳﾞ","ｶ","ｹ"
    };
    std::string out;
    out.reserve(utf8.size());
    size_t i = 0;
    while (i < utf8.size()) {
        unsigned char b0 = static_cast<unsigned char>(utf8[i]);
        if (b0 < 0x80) {
            out.push_back(utf8[i]);
            i += 1;
        } else if ((b0 & 0xF0) == 0xE0 && i + 2 < utf8.size()) {
            unsigned char b1 = static_cast<unsigned char>(utf8[i + 1]);
            unsigned char b2 = static_cast<unsigned char>(utf8[i + 2]);
            uint32_t cp = ((b0 & 0x0F) << 12) | ((b1 & 0x3F) << 6) | (b2 & 0x3F);
            if (cp >= 0x3041 && cp <= 0x3096) {
                out += kHalfMap[cp - 0x3041];
            } else if (cp == 0x30FC) {
                out += "ｰ";
            } else if (cp == 0x3001) {
                out += "､";
            } else if (cp == 0x3002) {
                out += "｡";
            } else {
                out.append(utf8, i, 3);
            }
            i += 3;
        } else {
            size_t clen = ((b0 & 0xE0) == 0xC0) ? 2 : ((b0 & 0xF8) == 0xF0 ? 4 : 1);
            clen = std::min(clen, utf8.size() - i);
            out.append(utf8, i, clen);
            i += clen;
        }
    }
    return out;
}

void MozcCoreEngine::flushPendingRomajiAsRaw() {
    if (!pendingRomaji_.empty()) {
        if (pendingRomaji_ == "n") {
            committedHiragana_ += "ん";
        } else {
            committedHiragana_ += pendingRomaji_;
        }
        pendingRomaji_.clear();
    }
}

void MozcCoreEngine::processRomajiChar(char ch) {
    char lower = static_cast<char>(std::tolower(static_cast<unsigned char>(ch)));
    const bool isPunct = (lower == ',' || lower == '.' || lower == '[' || lower == ']' || lower == '/' || lower == '~' || lower == '-');
    if ((lower < 'a' || lower > 'z') && !isPunct && lower != '\'') {
        flushPendingRomajiAsRaw();
        committedHiragana_.push_back(ch);
        return;
    }

    if (pendingRomaji_ == "n" && lower != 'n' && lower != 'y' && !isVowel(lower) && lower != '\'' && lower != 'x') {
        committedHiragana_ += "ん";
        pendingRomaji_.clear();
    }

    if (pendingRomaji_.size() == 1 &&
        isConsonant(pendingRomaji_[0]) &&
        pendingRomaji_[0] == lower &&
        lower != 'n') {
        committedHiragana_ += "っ";
        return;
    }

    pendingRomaji_.push_back(lower);

    for (const auto& rule : ROMAJI_TABLE) {
        if (pendingRomaji_ == rule.romaji) {
            committedHiragana_ += rule.kana;
            pendingRomaji_.clear();
            return;
        }
    }

    bool isPrefix = false;
    for (const auto& rule : ROMAJI_TABLE) {
        if (startsWith(rule.romaji, pendingRomaji_)) {
            isPrefix = true;
            break;
        }
    }
    if (!isPrefix) {
        char last = pendingRomaji_.back();
        pendingRomaji_.pop_back();
        committedHiragana_ += pendingRomaji_;
        pendingRomaji_.clear();
        if (last != '\'') {
            pendingRomaji_.push_back(last);
            for (const auto& rule : ROMAJI_TABLE) {
                if (pendingRomaji_ == rule.romaji) {
                    committedHiragana_ += rule.kana;
                    pendingRomaji_.clear();
                    break;
                }
            }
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

MozcState MozcCoreEngine::inputText(const std::string& utf8) {
    size_t i = 0;
    while (i < utf8.size()) {
        unsigned char b = static_cast<unsigned char>(utf8[i]);
        if (b < 0x80) {
            if (japaneseMode_) {
                processRomajiChar(utf8[i]);
            } else {
                rawEnglish_.push_back(utf8[i]);
            }
            i += 1;
        } else {
            size_t clen = 1;
            if ((b & 0xE0) == 0xC0) clen = 2;
            else if ((b & 0xF0) == 0xE0) clen = 3;
            else if ((b & 0xF8) == 0xF0) clen = 4;
            clen = std::min(clen, utf8.size() - i);
            if (japaneseMode_) {
                flushPendingRomajiAsRaw();
                committedHiragana_.append(utf8, i, clen);
            } else {
                rawEnglish_.append(utf8, i, clen);
            }
            i += clen;
        }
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
    return commitCandidateAndContinue(index).committedText;
}

MozcCommitResult MozcCoreEngine::commitCandidateAndContinue(int index) {
    MozcCommitResult res;
    MozcState st = currentState();
    if (st.composingDisplay.empty()) {
        return res;
    }

    int consumedChars = 0;
    if (index >= 0 && index < static_cast<int>(st.candidates.size())) {
        res.committedText = st.candidates[index].text;
        consumedChars = st.candidates[index].consumedChars;
    } else {
        res.committedText = st.composingDisplay;
    }

    const std::vector<size_t> off = utf8CharOffsets(st.readingKey);
    const int totalChars = static_cast<int>(off.size()) - 1;

    if (consumedChars > 0 && consumedChars < totalChars && japaneseMode_) {
        // Partial-clause commit: advance composing by consumedChars
        std::string consumedReading = st.readingKey.substr(0, off[consumedChars]);
        std::string remReading = st.readingKey.substr(off[consumedChars]);
        if (!consumedReading.empty() && !res.committedText.empty()) {
            recordSelection(consumedReading, res.committedText, lastCommittedWord_);
            lastCommittedWord_ = res.committedText;
        }
        committedHiragana_ = remReading;
        pendingRomaji_.clear();
        res.nextState = currentState();
        res.isZeroQuery = false;
        return res;
    }

    if (!st.readingKey.empty() && !res.committedText.empty()) {
        recordSelection(st.readingKey, res.committedText, lastCommittedWord_);
        lastCommittedWord_ = res.committedText;
    }
    reset();
    res.nextState = getZeroQueryState(res.committedText);
    res.isZeroQuery = !res.nextState.candidates.empty();
    return res;
}

std::string MozcCoreEngine::commitRawComposing() {
    MozcState st = currentState();
    std::string result = st.composingDisplay;
    if (!result.empty()) {
        lastCommittedWord_ = result;
    }
    reset();
    return result;
}

MozcState MozcCoreEngine::currentState() const {
    return buildState();
}

MozcState MozcCoreEngine::getZeroQueryState(const std::string& prevCommitted) const {
    MozcState st;
    if (prevCommitted.empty() || !japaneseMode_) return st;
    std::vector<std::string> out;
    std::unordered_set<std::string> seen;

    // 1. User bigram learning predictions first
    if (learningEnabled_) {
        std::vector<std::pair<int, std::string>> learned;
        std::string prefix = prevCommitted + "\t";
        for (const auto& kv : bigramBoost_) {
            if (startsWith(kv.first, prefix)) {
                learned.push_back({kv.second, kv.first.substr(prefix.size())});
            }
        }
        std::sort(learned.begin(), learned.end(), [](const auto& a, const auto& b) {
            return a.first > b.first;
        });
        for (const auto& item : learned) {
            if (seen.insert(item.second).second) {
                out.push_back(item.second);
                if (out.size() >= 10) break;
            }
        }
    }

    // 2. Zero-query lexicon lookup (exact match or trailing char/suffix match)
    auto addFromKey = [&](const std::string& k) {
        auto it = zeroQueryMap_.find(k);
        if (it == zeroQueryMap_.end()) return;
        for (const auto& v : it->second) {
            if (seen.insert(v).second) {
                out.push_back(v);
                if (out.size() >= 12) return;
            }
        }
    };
    addFromKey(prevCommitted);
    if (out.size() < 6) {
        auto off = utf8CharOffsets(prevCommitted);
        if (off.size() >= 2) {
            addFromKey(prevCommitted.substr(off[off.size() - 2]));
        }
    }

    for (auto& s : out) {
        st.candidates.push_back({std::move(s), 0});
    }
    return st;
}

MozcState MozcCoreEngine::buildState() const {
    MozcState st;
    if (japaneseMode_) {
        std::string display = committedHiragana_ + pendingRomaji_;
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

MozcCoreEngine::ViterbiResult MozcCoreEngine::runViterbiNBest(
    const std::string& key,
    size_t maxResults
) const {
    ViterbiResult res;
    if (key.empty() || maxResults == 0) return res;
    const std::vector<size_t> off = utf8CharOffsets(key);
    const size_t nChars = off.size() - 1;
    if (nChars == 0) return res;

    res.forwardNodes.resize(nChars + 1);
    res.forwardNodes[0].push_back({0, 0, 0, 0, "", 0});

    for (size_t i = 0; i < nChars; ++i) {
        if (res.forwardNodes[i].empty()) continue;

        // Best minCost per previous rid at position i
        std::unordered_map<uint16_t, std::pair<int, std::string>> bestByRid;
        for (const auto& nd : res.forwardNodes[i]) {
            auto it = bestByRid.find(nd.rid);
            if (it == bestByRid.end() || nd.minCost < it->second.first) {
                bestByRid[nd.rid] = {nd.minCost, nd.surface};
            }
        }

        const size_t maxSpan = std::min<size_t>(16, nChars - i);
        bool found1Char = false;

        auto pushEdge = [&](size_t nextPos, uint16_t lid, uint16_t rid, int32_t wcost, const std::string& surf) {
            int bestC = 1000000000;
            for (const auto& kv : bestByRid) {
                int cc = getConnCost(kv.first, lid);
                int colBonus = 0;
                if (!collocations_.empty() && !kv.second.second.empty()) {
                    auto cit = collocations_.find(kv.second.second + "\t" + surf);
                    if (cit != collocations_.end()) colBonus = cit->second;
                }
                int tc = kv.second.first + cc + wcost - colBonus;
                if (tc < bestC) bestC = tc;
            }
            res.forwardNodes[nextPos].push_back({bestC, lid, rid, wcost, surf, static_cast<uint16_t>(i)});
        };

        // 1. User dictionary edges at position i
        for (const auto& ue : userDict_) {
            if (ue.reading.empty() || ue.word.empty()) continue;
            size_t remBytes = key.size() - off[i];
            if (ue.reading.size() <= remBytes && key.compare(off[i], ue.reading.size(), ue.reading) == 0) {
                size_t endByte = off[i] + ue.reading.size();
                auto oit = std::lower_bound(off.begin() + i + 1, off.end(), endByte);
                if (oit != off.end() && *oit == endByte) {
                    size_t j = static_cast<size_t>(oit - off.begin());
                    if (j == i + 1) found1Char = true;
                    pushEdge(j, nounLid_, nounLid_, 1500, ue.word);
                }
            }
        }

        // 2. System lexicon edges via O(log N) binary search
        if (!groups_.empty()) {
            for (size_t span = 1; span <= maxSpan; ++span) {
                std::string probe = key.substr(off[i], off[i + span] - off[i]);
                int gIdx = findReadingGroup(probe);
                if (gIdx < 0) continue;
                if (span == 1) found1Char = true;
                const ReadingGroup& grp = groups_[gIdx];
                for (uint16_t k = 0; k < grp.count; ++k) {
                    const LexEntry& le = lexEntries_[grp.offset + k];
                    int32_t wc = le.cost;
                    if (learningEnabled_) {
                        auto hit = historyBoost_.find(probe + "\t" + le.surface);
                        if (hit != historyBoost_.end()) {
                            wc -= std::min(hit->second * 450, 2200);
                        }
                    }
                    pushEdge(i + span, le.lid, le.rid, wc, le.surface);
                }
            }
        }

        if (!found1Char) {
            pushEdge(i + 1, nounLid_, nounLid_, 10000, key.substr(off[i], off[i + 1] - off[i]));
        }

        if (connN_ == 0) {
            static const std::unordered_set<std::string> kTestParticles = {
                "は", "が", "を", "に", "の", "で", "と", "も", "へ", "や",
                "か", "ね", "よ", "な", "て", "た", "だ"
            };
            std::string one = key.substr(off[i], off[i + 1] - off[i]);
            if (kTestParticles.count(one)) {
                pushEdge(i + 1, nounLid_, nounLid_, 200, one);
            }
        }

        // Prune nodes at i + 1 keeping best per rid (up to 48)
        if (res.forwardNodes[i + 1].size() > 48) {
            auto& nxt = res.forwardNodes[i + 1];
            std::unordered_map<uint16_t, ClauseNode> bestPerRid;
            for (const auto& nd : nxt) {
                auto it = bestPerRid.find(nd.rid);
                if (it == bestPerRid.end() || nd.minCost < it->second.minCost) {
                    bestPerRid[nd.rid] = nd;
                }
            }
            nxt.clear();
            for (auto& kv : bestPerRid) nxt.push_back(std::move(kv.second));
            if (nxt.size() > 48) {
                std::sort(nxt.begin(), nxt.end(), [](const ClauseNode& a, const ClauseNode& b) {
                    return a.minCost < b.minCost;
                });
                nxt.resize(48);
            }
        }
    }

    // Backward A* from EOS (pos = nChars, lid = 0)
    struct AStarItem {
        int f;
        int g;
        size_t pos;
        uint16_t nextLid;
        std::vector<std::pair<std::string, uint16_t>> segsRev;
        bool operator>(const AStarItem& o) const { return f > o.f; }
    };
    std::priority_queue<AStarItem, std::vector<AStarItem>, std::greater<AStarItem>> pq;
    for (const auto& nd : res.forwardNodes[nChars]) {
        int ccEos = getConnCost(nd.rid, 0);
        pq.push({nd.minCost + ccEos, nd.wcost + ccEos, nd.startChar, nd.lid, {{nd.surface, nd.startChar}}});
    }

    std::unordered_set<std::string> seenOut;
    int pops = 0;
    while (!pq.empty() && res.nBest.size() < maxResults && pops < 1500) {
        AStarItem top = pq.top();
        pq.pop();
        ++pops;
        if (top.pos == 0) {
            std::string full;
            for (auto it = top.segsRev.rbegin(); it != top.segsRev.rend(); ++it) {
                full += it->first;
            }
            if (!full.empty() && seenOut.insert(full).second) {
                if (res.nBest.empty() && top.segsRev.size() >= 2) {
                    static const std::unordered_set<std::string> kClauseParticles = {
                        "は", "が", "を", "に", "の", "で", "と", "も", "へ", "から", "まで"
                    };
                    const auto& firstSeg = top.segsRev.back();
                    size_t secondStart = top.segsRev[top.segsRev.size() - 2].second;
                    if (top.segsRev.size() >= 3 && kClauseParticles.count(top.segsRev[top.segsRev.size() - 2].first)) {
                        size_t thirdStart = top.segsRev[top.segsRev.size() - 3].second;
                        if (thirdStart > 0 && thirdStart < nChars) {
                            res.firstClauseSurface = firstSeg.first + top.segsRev[top.segsRev.size() - 2].first;
                            res.firstClauseChars = static_cast<int>(thirdStart);
                        }
                    } else if (secondStart > 0 && secondStart < nChars) {
                        res.firstClauseSurface = firstSeg.first;
                        res.firstClauseChars = static_cast<int>(secondStart);
                    }
                }
                res.nBest.push_back(std::move(full));
            }
            continue;
        }
        for (const auto& nd : res.forwardNodes[top.pos]) {
            int cc = getConnCost(nd.rid, top.nextLid);
            auto nextSegs = top.segsRev;
            nextSegs.push_back({nd.surface, nd.startChar});
            pq.push({nd.minCost + cc + top.g, nd.wcost + cc + top.g, nd.startChar, nd.lid, std::move(nextSegs)});
        }
    }

    return res;
}

std::vector<MozcCandidate> MozcCoreEngine::buildCandidates(
    const std::string& display,
    const std::string& key
) const {
    struct ScoredCand {
        std::string text;
        int score;
        int consumedChars;
    };
    std::vector<ScoredCand> scored;
    std::unordered_set<std::string> seenFull;

    auto addCand = [&](const std::string& w, int baseScore, const std::string& rKey, int consumed = 0) {
        if (w.empty()) return;
        if (consumed == 0 && !seenFull.insert(w).second) return;
        int boost = 0;
        if (learningEnabled_) {
            auto it = historyBoost_.find(rKey + "\t" + w);
            if (it != historyBoost_.end()) {
                boost += it->second * 600;
            }
            if (!lastCommittedWord_.empty()) {
                auto bit = bigramBoost_.find(lastCommittedWord_ + "\t" + w);
                if (bit != bigramBoost_.end()) {
                    boost += bit->second * 450;
                }
            }
        }
        scored.push_back({w, baseScore + boost, consumed});
    };

    std::string lowerKey = toLowerAscii(key);
    bool hasExactMatch = false;

    // 1. User custom dictionary (exact + prefix)
    for (const auto& entry : userDict_) {
        std::string entryReadingLower = toLowerAscii(entry.reading);
        if (entry.reading == key || entryReadingLower == lowerKey) {
            hasExactMatch = true;
            addCand(entry.word, 11000, key);
        } else if (!key.empty() &&
                   (startsWith(entry.reading, key) || startsWith(entryReadingLower, lowerKey))) {
            addCand(entry.word, 9200 - static_cast<int>(entry.reading.size()) * 10, entry.reading);
        }
    }

    if (japaneseMode_) {
        const std::vector<size_t> off = utf8CharOffsets(key);
        const size_t nChars = off.size() - 1;

        // 2. Learned history exact & prefix boost
        if (learningEnabled_ && !key.empty()) {
            for (const auto& kv : historyBoost_) {
                size_t tab = kv.first.find('\t');
                if (tab == std::string::npos) continue;
                std::string r = kv.first.substr(0, tab);
                std::string w = kv.first.substr(tab + 1);
                if (r == key) {
                    addCand(w, 8800, r);
                } else if (startsWith(r, key)) {
                    addCand(w, 6900 - static_cast<int>(r.size()) * 15, r);
                }
            }
        }

        // 3. Reading corrections (e.g. ふいんき -> 雰囲気)
        for (const auto& rc : readingCorrections_) {
            if (rc.errReading == key) {
                addCand(rc.word, 7600, key);
            }
        }

        // 4. Exact lexicon match (BOS + entry.cost + EOS)
        if (!key.empty() && !groups_.empty()) {
            int gIdx = findReadingGroup(key);
            if (gIdx >= 0) {
                hasExactMatch = true;
                const ReadingGroup& grp = groups_[gIdx];
                for (uint16_t k = 0; k < grp.count; ++k) {
                    const LexEntry& le = lexEntries_[grp.offset + k];
                    int pathCost = getConnCost(0, le.lid) + le.cost + getConnCost(le.rid, 0);
                    addCand(le.surface, 9500 - std::min(pathCost / 2, 6200), key);
                }
            }
        }

        // 5. Viterbi + Backward A* N-Best Multi-Clause Conversion (>= 2 chars)
        ViterbiResult vit;
        if (nChars >= 2) {
            vit = runViterbiNBest(key, 12);
            int baseV = hasExactMatch ? 7600 : 8600;
            for (size_t i = 0; i < vit.nBest.size(); ++i) {
                addCand(vit.nBest[i], baseV - static_cast<int>(i) * 160, key);
            }
            // Partial-clause candidate (allows tapping 1st clause like "今日は" to commit & continue)
            if (!vit.firstClauseSurface.empty() && vit.firstClauseChars > 0 && vit.firstClauseChars < static_cast<int>(nChars)) {
                if (seenFull.find(vit.firstClauseSurface) == seenFull.end()) {
                    addCand(vit.firstClauseSurface, 6150, key.substr(0, off[vit.firstClauseChars]), vit.firstClauseChars);
                }
            }
        }

        // 6. Whole-word prefix predictions (scan up to 4000 reading groups, cost-ranked)
        if (!key.empty() && !groups_.empty()) {
            int startIdx = findFirstPrefixGroup(key);
            if (startIdx >= 0) {
                struct PrefixHit {
                    std::string surface;
                    std::string reading;
                    int score;
                };
                std::vector<PrefixHit> phits;
                int scannedGroups = 0;
                for (size_t gi = static_cast<size_t>(startIdx); gi < groups_.size() && scannedGroups < 12000; ++gi) {
                    const ReadingGroup& grp = groups_[gi];
                    if (!startsWith(grp.reading, key)) break;
                    if (grp.reading != key) {
                        int lenDelta = static_cast<int>((grp.reading.size() - key.size()) / 3);
                        uint16_t take = std::min<uint16_t>(grp.count, 3);
                        for (uint16_t k = 0; k < take; ++k) {
                            const LexEntry& le = lexEntries_[grp.offset + k];
                            if (nChars == 1 && le.cost > 5500) continue;
                            int pathCost = getConnCost(0, le.lid) + le.cost + getConnCost(le.rid, 0);
                            int sc = 7300 - std::min(pathCost / 3, 4200) - lenDelta * 25;
                            phits.push_back({le.surface, grp.reading, sc});
                        }
                    }
                    ++scannedGroups;
                }
                std::sort(phits.begin(), phits.end(), [](const PrefixHit& a, const PrefixHit& b) {
                    return a.score > b.score;
                });
                const size_t cap = std::min<size_t>(phits.size(), 32);
                for (size_t i = 0; i < cap; ++i) {
                    addCand(phits[i].surface, phits[i].score, phits[i].reading);
                }
            }
        }

        // 7. Context-aware Multi-Clause + Final-Word Prefix Lattice Prediction
        if (nChars >= 3 && !vit.forwardNodes.empty() && !groups_.empty()) {
            struct MultiPred {
                uint32_t prefixIdx;
                uint32_t entryIdx;
                int score;
            };
            std::vector<std::string> convPrefixes;
            std::vector<MultiPred> mpreds;
            const size_t minSplit = (nChars > 6) ? (nChars - 6) : 1;
            for (size_t p = nChars - 1; p >= minSplit; --p) {
                if (vit.forwardNodes[p].empty()) continue;
                std::string tail = key.substr(off[p]);
                int startIdx = findFirstPrefixGroup(tail);
                if (startIdx < 0) continue;

                // Reconstruct best prefix surface ending at p (top 2 by minCost)
                auto nodesAtP = vit.forwardNodes[p];
                std::sort(nodesAtP.begin(), nodesAtP.end(), [](const ClauseNode& a, const ClauseNode& b) {
                    return a.minCost < b.minCost;
                });
                // Find prefix conversion via top Viterbi path of key[0..off[p]]
                auto prefixVit = runViterbiNBest(key.substr(0, off[p]), 1);
                std::string convPrefix = prefixVit.nBest.empty() ? key.substr(0, off[p]) : prefixVit.nBest[0];
                const uint32_t prefixIdx = static_cast<uint32_t>(convPrefixes.size());
                convPrefixes.push_back(std::move(convPrefix));
                const ClauseNode& prevNode = nodesAtP[0];

                int scanned = 0;
                for (size_t gi = static_cast<size_t>(startIdx); gi < groups_.size() && scanned < 12000; ++gi) {
                    const ReadingGroup& grp = groups_[gi];
                    if (!startsWith(grp.reading, tail)) break;
                    if (grp.reading == tail) {
                        ++scanned;
                        continue;
                    }
                    int lenDelta = static_cast<int>((grp.reading.size() - tail.size()) / 3);
                    uint16_t take = std::min<uint16_t>(grp.count, 2);
                    for (uint16_t k = 0; k < take; ++k) {
                        const uint32_t entryIdx = grp.offset + k;
                        const LexEntry& le = lexEntries_[entryIdx];
                        if (p == nChars - 1 && le.cost > 5200) continue;
                        int cc = getConnCost(prevNode.rid, le.lid);
                        if (cc > 6000) continue;
                        int totalC = prevNode.minCost + cc + le.cost + lenDelta * 25;
                        int sc = 7600 - std::min(totalC / 4, 4800);
                        mpreds.push_back({prefixIdx, entryIdx, sc});
                    }
                    ++scanned;
                }
                if (p == minSplit) break;
            }
            std::sort(mpreds.begin(), mpreds.end(), [](const MultiPred& a, const MultiPred& b) {
                return a.score > b.score;
            });
            const size_t mcap = std::min<size_t>(mpreds.size(), 18);
            for (size_t i = 0; i < mcap; ++i) {
                addCand(convPrefixes[mpreds[i].prefixIdx] + lexEntries_[mpreds[i].entryIdx].surface, mpreds[i].score, key);
            }
        }

        // 8. Productive verb/adjective suffix predictions (e.g. たべ -> 食べたい / 食べます / 食べている)
        if (nChars >= 2 && !suffixes_.empty() && !groups_.empty()) {
            int gIdx = findReadingGroup(key);
            if (gIdx >= 0) {
                const ReadingGroup& grp = groups_[gIdx];
                uint16_t take = std::min<uint16_t>(grp.count, 2);
                for (uint16_t k = 0; k < take; ++k) {
                    const LexEntry& le = lexEntries_[grp.offset + k];
                    for (const auto& suf : suffixes_) {
                        int cc = getConnCost(le.rid, suf.lid);
                        if (cc < 3600 && le.cost < 5000) {
                            int sc = 6500 - (cc + le.cost + suf.cost) / 6;
                            addCand(le.surface + suf.surface, sc, key + suf.reading);
                        }
                    }
                }
            }
        }

        // 9. Pending-romaji consonant prefix expansion (e.g. arigat -> ありがとう, kyouhat -> 今日は天気)
        if (!pendingRomaji_.empty() && pendingRomaji_ != "n" && !groups_.empty()) {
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
                int sIdx = findFirstPrefixGroup(kp);
                if (sIdx >= 0) {
                    int scanned = 0;
                    for (size_t gi = static_cast<size_t>(sIdx); gi < groups_.size() && scanned < 60; ++gi) {
                        const ReadingGroup& grp = groups_[gi];
                        if (!startsWith(grp.reading, kp)) break;
                        const LexEntry& le = lexEntries_[grp.offset];
                        int sc = (grp.reading == kp ? 6800 : 6100) - std::min(static_cast<int>(le.cost) / 3, 3000);
                        addCand(le.surface, sc, grp.reading);
                        ++scanned;
                    }
                }
                // Also try multi-clause tail match if kp >= 3 chars
                auto kpOff = utf8CharOffsets(kp);
                if (kpOff.size() >= 4 && sIdx < 0) {
                    auto kpVit = runViterbiNBest(kp, 1);
                    if (!kpVit.nBest.empty()) {
                        addCand(kpVit.nBest[0], 6050, kp);
                    }
                }
            }
        }

        // 10. Dynamic Date/Time conversions
        if (key == "きょう" || key == "あした" || key == "きのう" || key == "いま" || key == "ことし") {
            std::time_t now = std::time(nullptr);
            if (key == "あした") now += 86400;
            else if (key == "きのう") now -= 86400;
            std::tm tmBuf{};
            if (localtime_r(&now, &tmBuf) != nullptr) {
                char buf[64];
                if (key == "いま") {
                    std::snprintf(buf, sizeof(buf), "%02d:%02d", tmBuf.tm_hour, tmBuf.tm_min);
                    addCand(buf, 5200, key);
                } else if (key == "ことし") {
                    std::snprintf(buf, sizeof(buf), "%d年", tmBuf.tm_year + 1900);
                    addCand(buf, 5200, key);
                } else {
                    std::snprintf(buf, sizeof(buf), "%d月%d日", tmBuf.tm_mon + 1, tmBuf.tm_mday);
                    addCand(buf, 5200, key);
                    std::snprintf(buf, sizeof(buf), "%04d/%02d/%02d", tmBuf.tm_year + 1900, tmBuf.tm_mon + 1, tmBuf.tm_mday);
                    addCand(buf, 5000, key);
                }
            }
        }

        // 11. Single-Kanji fallback (1..4 chars)
        if (nChars <= 4) {
            auto skit = singleKanji_.find(key);
            if (skit != singleKanji_.end()) {
                auto skOff = utf8CharOffsets(skit->second);
                for (size_t i = 0; i + 1 < skOff.size() && i < 20; ++i) {
                    std::string ch = skit->second.substr(skOff[i], skOff[i + 1] - skOff[i]);
                    addCand(ch, 3400 - static_cast<int>(i) * 30, key);
                }
            }
        }

        // 12. Hiragana, Katakana, Half-width Katakana fallbacks (always reachable inside candidate cap)
        std::string hiraFallback = (pendingRomaji_ == "n") ? (committedHiragana_ + "ん") : display;
        addCand(hiraFallback, 4800, key);
        std::string kata = hiraganaToKatakana(hiraFallback);
        if (kata != hiraFallback) {
            addCand(kata, 4700, key);
        }
        std::string halfKata = hiraganaToHalfKatakana(hiraFallback);
        if (halfKata != hiraFallback && halfKata != kata) {
            addCand(halfKata, 4500, key);
        }
    } else {
        addCand(display, 8000, key);
        std::string lowerDisplay = toLowerAscii(display);
        if (!lowerDisplay.empty() && !systemEnDict_.empty()) {
            struct EnHit {
                size_t idx;
                int score;
            };
            std::vector<EnHit> prefixHits;
            prefixHits.reserve(64);
            int prefixHitCount = 0;

            int startIdx = findFirstEnWithPrefix(lowerDisplay);
            if (startIdx >= 0) {
                int scanned = 0;
                for (size_t i = static_cast<size_t>(startIdx); i < systemEnDict_.size() && scanned < 4000; ++i, ++scanned) {
                    const EnDictEntry& e = systemEnDict_[i];
                    if (!startsWith(e.lowerWord, lowerDisplay)) break;
                    ++prefixHitCount;
                    if (e.lowerWord == lowerDisplay) {
                        std::string adapted = applyEnglishCasing(e.word, display);
                        int sc = (adapted != display) ? 8400 : 7900;
                        prefixHits.push_back({i, sc});
                    } else {
                        int lenDelta = static_cast<int>(e.lowerWord.size() - lowerDisplay.size());
                        int rankPenalty = std::min(e.rank / 12, 3200);
                        int sc = 7400 - rankPenalty - std::min(lenDelta * 35, 700);
                        prefixHits.push_back({i, sc});
                    }
                }
                std::sort(prefixHits.begin(), prefixHits.end(), [](const EnHit& a, const EnHit& b) {
                    return a.score > b.score;
                });
                const size_t pcap = std::min<size_t>(prefixHits.size(), 60);
                for (size_t i = 0; i < pcap; ++i) {
                    const EnDictEntry& e = systemEnDict_[prefixHits[i].idx];
                    addCand(applyEnglishCasing(e.word, display), prefixHits[i].score, key);
                }
            }

            // Conditional distance-1 fuzzy search when exact prefix hits < 3
            if (lowerDisplay.size() >= 3 && prefixHitCount < 3) {
                std::vector<EnHit> fuzzyHits;
                fuzzyHits.reserve(32);
                const size_t dlen = lowerDisplay.size();

                auto scanBucket = [&](char lead, bool sameFirstOnly) {
                    std::string p(1, lead);
                    int bIdx = findFirstEnWithPrefix(p);
                    if (bIdx < 0) return;
                    for (size_t i = static_cast<size_t>(bIdx); i < systemEnDict_.size(); ++i) {
                        const EnDictEntry& e = systemEnDict_[i];
                        if (e.lowerWord.empty() || e.lowerWord[0] != lead) break;
                        const size_t wlen = e.lowerWord.size();
                        if (sameFirstOnly) {
                            if (wlen != dlen) continue;
                            if (e.lowerWord.compare(1, std::string::npos, lowerDisplay, 1, std::string::npos) != 0) continue;
                        } else {
                            if (wlen + 1 < dlen || wlen > dlen + 1) continue;
                            if (!isDamerauDist1(lowerDisplay, e.lowerWord)) continue;
                        }
                        int base = (prefixHitCount == 0) ? 8200 : 7100;
                        int penalty = std::min(e.rank / 10, 2600) + (lead != lowerDisplay[0] ? 120 : 0);
                        fuzzyHits.push_back({i, base - penalty});
                    }
                };

                char c0 = lowerDisplay[0];
                if (c0 >= 'a' && c0 <= 'z') {
                    scanBucket(c0, false);
                }
                char c1 = lowerDisplay[1];
                if (c1 >= 'a' && c1 <= 'z' && c1 != c0) {
                    scanBucket(c1, false);
                }
                if (fuzzyHits.size() < 5 && c0 >= 'a' && c0 <= 'z') {
                    const char* neighbors = qwertyNeighbors(c0);
                    for (const char* p = neighbors; *p != '\0'; ++p) {
                        if (*p != c1) scanBucket(*p, true);
                    }
                }
                std::sort(fuzzyHits.begin(), fuzzyHits.end(), [](const EnHit& a, const EnHit& b) {
                    return a.score > b.score;
                });
                const size_t fcap = std::min<size_t>(fuzzyHits.size(), 16);
                for (size_t i = 0; i < fcap; ++i) {
                    const EnDictEntry& e = systemEnDict_[fuzzyHits[i].idx];
                    addCand(applyEnglishCasing(e.word, display), fuzzyHits[i].score, key);
                }
            }
        }
    }

    std::stable_sort(scored.begin(), scored.end(), [](const ScoredCand& a, const ScoredCand& b) {
        return a.score > b.score;
    });

    std::vector<MozcCandidate> out;
    const size_t limit = std::min<size_t>(scored.size(), 120);
    out.reserve(limit);
    for (size_t i = 0; i < limit; ++i) {
        out.push_back({std::move(scored[i].text), scored[i].consumedChars});
    }
    return out;
}

void MozcCoreEngine::recordSelection(const std::string& reading, const std::string& word, const std::string& prevWord) {
    if (!learningEnabled_ || reading.empty() || word.empty()) return;
    historyBoost_[reading + "\t" + word] += 1;
    if (!prevWord.empty()) {
        bigramBoost_[prevWord + "\t" + word] += 1;
    }
    saveHistory();
}

void MozcCoreEngine::loadHistory() {
    historyBoost_.clear();
    bigramBoost_.clear();
    if (historyPath_.empty()) return;
    std::ifstream ifs(historyPath_);
    if (!ifs.is_open()) return;
    std::string line;
    while (std::getline(ifs, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (startsWith(line, "B\t")) {
            std::string rest = line.substr(2);
            size_t t1 = rest.find('\t');
            if (t1 == std::string::npos) continue;
            size_t t2 = rest.find('\t', t1 + 1);
            if (t2 == std::string::npos) continue;
            int cnt = std::atoi(rest.substr(t2 + 1).c_str());
            if (cnt > 0) bigramBoost_[rest.substr(0, t2)] = cnt;
        } else {
            size_t t1 = line.find('\t');
            if (t1 == std::string::npos) continue;
            size_t t2 = line.find('\t', t1 + 1);
            if (t2 == std::string::npos) continue;
            int cnt = std::atoi(line.substr(t2 + 1).c_str());
            if (cnt > 0) historyBoost_[line.substr(0, t2)] = cnt;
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
    for (const auto& kv : bigramBoost_) {
        ofs << "B\t" << kv.first << '\t' << kv.second << '\n';
    }
}

void MozcCoreEngine::initDefaultLexicon() {
    if (systemEnDict_.empty()) {
        std::vector<std::string> defaultEn = {
            "about", "after", "again", "also", "always", "and", "another", "cometype",
            "any", "app", "are", "around", "back", "because", "been", "before", "best",
            "better", "between", "both", "but", "call", "came", "can", "change", "chat",
            "check", "code", "come", "could", "custom", "data", "day", "delete", "design",
            "dictionary", "different", "does", "done", "down", "each", "edit", "email",
            "emoji", "enable", "end", "english", "enter", "even", "every", "example",
            "fast", "file", "find", "first", "follow", "for", "format", "from", "full",
            "game", "get", "give", "good", "great", "grid", "group", "had", "has", "have",
            "hello", "help", "her", "here", "high", "home", "how", "icon", "image", "ime",
            "import", "input", "into", "just", "keep", "key", "keyboard", "know",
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
        systemEnDict_.reserve(defaultEn.size());
        for (size_t i = 0; i < defaultEn.size(); ++i) {
            std::string w = defaultEn[i];
            std::string lw = toLowerAscii(w);
            systemEnDict_.push_back({std::move(w), std::move(lw), static_cast<int>(i + 1)});
        }
    }
    if (!groups_.empty()) return;

    std::unordered_map<std::string, std::vector<LexEntry>> seedMap;
    auto add = [&](const char* r, const char* w, int16_t c) {
        seedMap[r].push_back({nounLid_, nounLid_, c, w});
    };
    add("きょう", "今日", 100);
    add("てんき", "天気", 100);
    add("は", "は", 0);
    add("の", "の", 0);
    add("ありがとう", "ありがとう", 100);
    add("おはようございます", "おはようございます", 100);
    finalizeLexiconFromMap(seedMap);
}

} // namespace antigravity::mozc
