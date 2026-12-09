#pragma once

#include <string>
#include <unordered_map>
#include <vector>

namespace antigravity::mozc {

struct DictEntry {
    std::string reading;
    std::string word;
    std::string pos;
    int baseCost = 100;
};

struct EnDictEntry {
    std::string word;
    int rank = 1000;
};

struct MozcState {
    std::string composingDisplay;   // e.g. "きょう" or "hello"
    std::string readingKey;         // normalized key for dictionary lookup
    std::vector<std::string> candidates;
};

class MozcCoreEngine {
public:
    MozcCoreEngine();

    void initialize(const std::string& historyFilePath);
    void setJapaneseMode(bool isJapanese);
    bool isJapaneseMode() const { return japaneseMode_; }

    void setLearningEnabled(bool enabled);
    bool isLearningEnabled() const { return learningEnabled_; }

    void clearHistory();

    static constexpr size_t MAX_SYSTEM_JP_ENTRIES = 500000;

    void reloadUserDictionary(const std::vector<DictEntry>& entries);
    void loadSystemDictionaries(const std::string& jpTsv, const std::string& enTsv);
    void loadSystemDictionariesFromFiles(
        const std::string& baseJpTsv,
        const std::string& enTsv,
        const std::vector<std::string>& extraJpFilePaths
    );

    MozcState inputChar(char ch);
    MozcState backspace();
    std::string commitCandidate(int index);
    std::string commitRawComposing();
    void reset();

    MozcState currentState() const;

    static std::string hiraganaToKatakana(const std::string& utf8);
    static void popLastUtf8Char(std::string& s);

private:
    bool japaneseMode_ = true;
    bool learningEnabled_ = true;
    std::string historyPath_;

    std::string committedHiragana_;
    std::string pendingRomaji_;
    std::string rawEnglish_;

    std::vector<DictEntry> systemJpDict_;
    std::vector<EnDictEntry> systemEnDict_;
    std::vector<DictEntry> userDict_;
    std::unordered_map<std::string, int> historyBoost_; // key: reading + "\t" + word -> frequency

    void initSystemDictionaries();
    void sortSystemDictionaries();
    void loadHistory();
    void saveHistory() const;
    void recordSelection(const std::string& reading, const std::string& word);

    void processRomajiChar(char lowerCh);
    std::vector<std::string> buildClauseConversions(const std::string& key, size_t maxResults = 8) const;
    std::vector<std::string> buildMultiWordPredictions(const std::string& key, size_t maxResults = 10) const;
    std::vector<std::string> buildCandidates(const std::string& display, const std::string& key) const;
};

} // namespace antigravity::mozc
