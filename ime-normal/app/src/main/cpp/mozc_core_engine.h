#pragma once

#include <cstdint>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

namespace antigravity::mozc {

struct DictEntry {
    std::string reading;
    std::string word;
    std::string pos;
    int baseCost = 100;
};

struct LexEntry {
    uint16_t lid = 1851;
    uint16_t rid = 1851;
    int16_t cost = 3000;
    std::string surface;
};

struct ReadingGroup {
    std::string reading;
    uint32_t offset = 0;
    uint16_t count = 0;
};

struct EnDictEntry {
    std::string word;
    std::string lowerWord;
    int rank = 1000;
};

struct MozcCandidate {
    std::string text;
    int consumedChars = 0; // 0 or totalChars means full composing consumed
};

struct MozcState {
    std::string composingDisplay;   // e.g. "きょう" or "hello"
    std::string readingKey;         // normalized key for dictionary lookup
    std::vector<MozcCandidate> candidates;
};

struct MozcCommitResult {
    std::string committedText;
    MozcState nextState;
    bool isZeroQuery = false;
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
    void removeHistoryEntry(const std::string& reading, const std::string& word);

    static constexpr size_t MAX_SYSTEM_JP_ENTRIES = 1200000;

    void reloadUserDictionary(const std::vector<DictEntry>& entries);
    void loadSystemDictionaries(const std::string& jpTsv, const std::string& enTsv);
    void loadSystemDictionariesFromFiles(
        const std::string& baseJpTsv,
        const std::string& enTsv,
        const std::vector<std::string>& extraJpFilePaths
    );
    bool loadBinaryAssets(
        const uint8_t* lexZ, size_t lexZSize,
        const uint8_t* connZ, size_t connZSize,
        const uint8_t* auxZ, size_t auxZSize,
        const std::string& enTsv,
        const std::vector<std::string>& extraJpFilePaths
    );

    MozcState inputChar(char ch);
    MozcState inputText(const std::string& utf8);
    MozcState backspace();
    std::string commitCandidate(int index);
    MozcCommitResult commitCandidateAndContinue(int index);
    std::string commitRawComposing();
    void reset();

    MozcState currentState() const;
    MozcState getZeroQueryState(const std::string& prevCommitted) const;

    static std::string hiraganaToKatakana(const std::string& utf8);
    static std::string hiraganaToHalfKatakana(const std::string& utf8);
    static void popLastUtf8Char(std::string& s);

private:
    bool japaneseMode_ = true;
    bool learningEnabled_ = true;
    std::string historyPath_;

    std::string committedHiragana_;
    std::string pendingRomaji_;
    std::string rawEnglish_;
    std::string lastCommittedWord_;

    // Sorted lexicon (ReadingGroup + contiguous LexEntry array)
    std::vector<ReadingGroup> groups_;
    std::vector<LexEntry> lexEntries_;

    // Connection matrix (MCON)
    uint16_t connN_ = 0;
    uint16_t connR_ = 0;
    uint16_t connC_ = 0;
    std::vector<uint16_t> rowMap_;
    std::vector<uint16_t> colMap_;
    std::vector<int16_t> bosRow_;
    std::vector<int16_t> eosCol_;
    std::vector<uint8_t> connTable_;

    // Aux metadata (MAUX)
    uint16_t nounLid_ = 1851;
    uint16_t properNounLid_ = 1920;
    uint16_t symbolLid_ = 1851;
    std::unordered_set<uint16_t> sahenIds_;
    struct SuffixRule {
        std::string reading;
        uint16_t lid;
        uint16_t rid;
        int16_t cost;
        std::string surface;
    };
    std::vector<SuffixRule> suffixes_;
    struct ReadingCorrection {
        std::string errReading;
        std::string corReading;
        std::string word;
    };
    std::vector<ReadingCorrection> readingCorrections_;
    std::unordered_map<std::string, std::string> singleKanji_;
    std::unordered_map<std::string, std::vector<std::string>> zeroQueryMap_;
    std::unordered_map<std::string, int> collocations_; // "prev\tnext" -> bonus

    std::vector<EnDictEntry> systemEnDict_;
    std::vector<DictEntry> userDict_;
    std::unordered_map<std::string, int> historyBoost_;       // "reading\tword" -> score
    std::unordered_map<std::string, int> bigramBoost_;        // "prevWord\tnextWord" -> score

    void initDefaultLexicon();
    void loadEnTsv(const std::string& enTsv);
    void loadExtraTsvFiles(
        std::unordered_map<std::string, std::vector<LexEntry>>& tempMap,
        const std::vector<std::string>& extraJpFilePaths
    );
    void finalizeLexiconFromMap(std::unordered_map<std::string, std::vector<LexEntry>>& tempMap);

    int getConnCost(uint16_t rid, uint16_t lid) const;
    int findReadingGroup(const std::string& reading) const;
    int findFirstPrefixGroup(const std::string& prefix) const;
    int findFirstEnWithPrefix(const std::string& lowerPrefix) const;

    void loadHistory();
    void saveHistory() const;
    void recordSelection(const std::string& reading, const std::string& word, const std::string& prevWord);

    void processRomajiChar(char ch);
    void flushPendingRomajiAsRaw();

    struct ClauseNode {
        int minCost = 0;
        uint16_t lid = 0;
        uint16_t rid = 0;
        int32_t wcost = 0;
        std::string surface;
        uint16_t startChar = 0;
    };
    struct ViterbiResult {
        std::vector<std::string> nBest;
        std::string firstClauseSurface;
        int firstClauseChars = 0;
        std::vector<std::vector<ClauseNode>> forwardNodes;
    };

    ViterbiResult runViterbiNBest(const std::string& key, size_t maxResults = 8) const;
    MozcState buildState() const;
    std::vector<MozcCandidate> buildCandidates(const std::string& display, const std::string& key) const;
};

} // namespace antigravity::mozc
