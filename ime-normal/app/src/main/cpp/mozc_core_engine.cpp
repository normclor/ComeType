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

    // 1. User custom dictionary (exact + prefix match; supports both hiragana & alphanumeric/symbol readings)
    for (const auto& entry : userDict_) {
        std::string entryReadingLower = toLowerAscii(entry.reading);
        if (entry.reading == key || entryReadingLower == lowerKey) {
            addCand(entry.word, 10000, key);
        } else if (!key.empty() &&
                   (startsWith(entry.reading, key) || startsWith(entryReadingLower, lowerKey))) {
            addCand(entry.word, 8500 - static_cast<int>(entry.reading.size()), entry.reading);
        }
    }

    if (japaneseMode_) {
        // 2. System Japanese lexicon (exact + prefix predictions)
        for (const auto& entry : systemJpDict_) {
            if (entry.reading == key) {
                addCand(entry.word, 7000 - entry.baseCost, key);
            } else if (!key.empty() && startsWith(entry.reading, key)) {
                addCand(entry.word, 5000 - entry.baseCost - static_cast<int>(entry.reading.size()), entry.reading);
            }
        }
        // 3. Raw Hiragana and Katakana fallbacks
        std::string hiraFallback = (pendingRomaji_ == "n") ? (committedHiragana_ + "ん") : display;
        addCand(hiraFallback, 3000, key);
        std::string kata = hiraganaToKatakana(hiraFallback);
        if (kata != hiraFallback) {
            addCand(kata, 2500, key);
        }
    } else {
        // 2. English realtime predictive suggestions
        addCand(display, 7500, key);
        std::string lowerDisplay = toLowerAscii(display);
        for (const auto& w : systemEnWords_) {
            std::string wl = toLowerAscii(w);
            if (wl == lowerDisplay) {
                addCand(w, 7000, key);
            } else if (startsWith(wl, lowerDisplay)) {
                addCand(w, 5500 - static_cast<int>(w.size()), key);
            }
        }
    }

    std::stable_sort(scored.begin(), scored.end(), [](const Scored& a, const Scored& b) {
        return a.score > b.score;
    });

    std::vector<std::string> out;
    const size_t limit = std::min<size_t>(scored.size(), 30);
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

    systemEnWords_ = {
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
}

} // namespace antigravity::mozc
