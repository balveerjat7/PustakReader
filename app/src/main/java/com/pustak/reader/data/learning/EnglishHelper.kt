package com.pustak.reader.data.learning

import com.pustak.reader.data.dictionary.DictionaryResult

data class VerbForms(
    val v1: String,
    val v2: String,
    val v3: String,
    val hindi: String
) {
    fun display(): String = "$v1 → $v2 → $v3"
}

data class IdiomMatch(
    val phrase: String,
    val meaning: String,
    val hindi: String,
    val example: String = ""
)

data class RootPart(
    val part: String,
    val role: String, // "prefix", "root", "suffix"
    val hint: String
)

enum class ReviewRating { HARD, GOOD, EASY }

data class ReviewSchedule(
    val masteryLevel: Int,
    val nextReviewAt: Long
)

object EnglishHelper {

    // Common irregular verbs encountered in novels (reverse-indexed across V1, V2, V3)
    private val verbList = listOf(
        VerbForms("be", "was / were", "been", "होना"),
        VerbForms("begin", "began", "begun", "शुरू करना"),
        VerbForms("bite", "bit", "bitten", "काटना"),
        VerbForms("break", "broke", "broken", "तोड़ना"),
        VerbForms("bring", "brought", "brought", "लाना"),
        VerbForms("build", "built", "built", "बनाना"),
        VerbForms("buy", "bought", "bought", "खरीदना"),
        VerbForms("catch", "caught", "caught", "पकड़ना"),
        VerbForms("choose", "chose", "chosen", "चुनना"),
        VerbForms("come", "came", "come", "आना"),
        VerbForms("draw", "drew", "drawn", "खींचना / चित्र बनाना"),
        VerbForms("drink", "drank", "drunk", "पीना"),
        VerbForms("drive", "drove", "driven", "चलाना"),
        VerbForms("eat", "ate", "eaten", "खाना"),
        VerbForms("fall", "fell", "fallen", "गिरना"),
        VerbForms("feel", "felt", "felt", "महसूस करना"),
        VerbForms("fight", "fought", "fought", "लड़ना"),
        VerbForms("find", "found", "found", "खोजना / पाना"),
        VerbForms("fly", "flew", "flown", "उड़ना"),
        VerbForms("forget", "forgot", "forgotten", "भूलना"),
        VerbForms("forgive", "forgave", "forgiven", "माफ़ करना"),
        VerbForms("freeze", "froze", "frozen", "जमना"),
        VerbForms("get", "got", "gotten / got", "पाना / प्राप्त करना"),
        VerbForms("give", "gave", "given", "देना"),
        VerbForms("go", "went", "gone", "जाना"),
        VerbForms("grow", "grew", "grown", "बढ़ना / उगना"),
        VerbForms("hear", "heard", "heard", "सुनना"),
        VerbForms("hide", "hid", "hidden", "छिपना / छिपाना"),
        VerbForms("hold", "held", "held", "पकड़ना / थामना"),
        VerbForms("keep", "kept", "kept", "रखना"),
        VerbForms("know", "knew", "known", "जानना"),
        VerbForms("lead", "led", "led", "नेतृत्व करना"),
        VerbForms("leave", "left", "left", "छोड़ना / निकलना"),
        VerbForms("lose", "lost", "lost", "खोना / हारना"),
        VerbForms("make", "made", "made", "बनाना"),
        VerbForms("meet", "met", "met", "मिलना"),
        VerbForms("pay", "paid", "paid", "चुकाना"),
        VerbForms("read", "read", "read", "पढ़ना"),
        VerbForms("rise", "rose", "risen", "उठना / उगना"),
        VerbForms("run", "ran", "run", "दौड़ना"),
        VerbForms("say", "said", "said", "कहना"),
        VerbForms("see", "saw", "seen", "देखना"),
        VerbForms("sell", "sold", "sold", "बेचना"),
        VerbForms("send", "sent", "sent", "भेजना"),
        VerbForms("shake", "shook", "shaken", "हिलाना / कांपना"),
        VerbForms("shine", "shone", "shone", "चमकना"),
        VerbForms("show", "showed", "shown", "दिखाना"),
        VerbForms("sing", "sang", "sung", "गाना"),
        VerbForms("sit", "sat", "sat", "बैठना"),
        VerbForms("sleep", "slept", "slept", "सोना"),
        VerbForms("speak", "spoke", "spoken", "बोलना"),
        VerbForms("spend", "spent", "spent", "खर्च करना / बिताना"),
        VerbForms("stand", "stood", "stood", "खड़े होना"),
        VerbForms("steal", "stole", "stolen", "चुराना"),
        VerbForms("strike", "struck", "struck", "प्रहार करना"),
        VerbForms("swim", "swam", "swum", "तैरना"),
        VerbForms("take", "took", "taken", "लेना"),
        VerbForms("teach", "taught", "taught", "सिखाना / पढ़ाना"),
        VerbForms("tear", "tore", "torn", "फाड़ना"),
        VerbForms("tell", "told", "told", "बताना"),
        VerbForms("think", "thought", "thought", "सोचना"),
        VerbForms("throw", "threw", "thrown", "फेंकना"),
        VerbForms("understand", "understood", "understood", "समझना"),
        VerbForms("wake", "woke", "woken", "जागना"),
        VerbForms("wear", "wore", "worn", "पहनना"),
        VerbForms("win", "won", "won", "जीतना"),
        VerbForms("write", "wrote", "written", "लिखना")
    )

    private val verbIndex: Map<String, VerbForms> by lazy {
        val map = mutableMapOf<String, VerbForms>()
        for (v in verbList) {
            listOf(v.v1, v.v2, v.v3).forEach { form ->
                form.split("/").map { it.trim().lowercase() }.forEach { clean ->
                    if (clean.isNotBlank()) map.putIfAbsent(clean, v)
                }
            }
        }
        map
    }

    fun lookupVerbForms(rawWord: String): VerbForms? {
        val clean = rawWord.trim().lowercase().trim('-', '\'', '’', '.', ',', '!', '?')
        if (clean.isBlank() || clean.contains(' ')) return null
        return verbIndex[clean]
    }

    // High-frequency English idioms & phrasal verbs
    private val idioms = listOf(
        IdiomMatch("give up", "Stop trying or quit.", "हार मान लेना / छोड़ देना", "Never give up on learning."),
        IdiomMatch("give in", "Surrender or finally agree after resisting.", "झुक जाना / मान जाना"),
        IdiomMatch("break down", "Stop working, or lose emotional control.", "खराब हो जाना / टूट जाना"),
        IdiomMatch("figure out", "Understand or solve something.", "समझ लेना / हल निकालना"),
        IdiomMatch("find out", "Discover a fact or secret.", "पता लगाना"),
        IdiomMatch("turn out", "End up happening in a particular way.", "नतीजा निकलना / साबित होना"),
        IdiomMatch("come across", "Find or meet by chance.", "अचानक मिल जाना"),
        IdiomMatch("run into", "Meet someone unexpectedly.", "अचानक टकरा जाना / मिलना"),
        IdiomMatch("get over", "Recover from sadness, illness, or a setback.", "उबर जाना / भूल जाना"),
        IdiomMatch("put off", "Postpone or delay doing something.", "टाल देना"),
        IdiomMatch("take off", "Leave the ground, remove clothes, or succeed fast.", "उड़ान भरना / उतारना"),
        IdiomMatch("make up", "Invent a story, or become friends again.", "बना लेना / सुलह करना"),
        IdiomMatch("set off", "Begin a journey.", "यात्रा पर निकल पड़ना"),
        IdiomMatch("hold on", "Wait for a moment, or grip tightly.", "रुको / कसकर पकड़े रहना"),
        IdiomMatch("carry on", "Continue doing something.", "जारी रखना"),
        IdiomMatch("fade away", "Slowly disappear or grow weaker.", "धीरे-धीरे गायब हो जाना"),
        IdiomMatch("look forward to", "Feel excited about something coming.", "बेसब्री से इंतज़ार करना"),
        IdiomMatch("look after", "Take care of someone or something.", "देखभाल करना"),
        IdiomMatch("call it a day", "Stop working for the rest of the day.", "आज का काम ख़त्म करना"),
        IdiomMatch("piece of cake", "Something very easy to do.", "बहुत आसान काम"),
        IdiomMatch("once in a blue moon", "Very rarely.", "कभी-कभार / ईद का चाँद"),
        IdiomMatch("at first glance", "When seen for the first time briefly.", "पहली नज़र में"),
        IdiomMatch("break the ice", "Start a friendly conversation.", "चुप्पी तोड़ना / बातचीत शुरू करना"),
        IdiomMatch("on edge", "Nervous, tense, or irritable.", "बेचैन / तनाव में"),
        IdiomMatch("lose track", "Stop paying attention to time or events.", "ध्यान खो बैठना / भूल जाना"),
        IdiomMatch("pull yourself together", "Calm down and regain self-control.", "खुद को संभालना"),
        IdiomMatch("keep an eye on", "Watch carefully.", "नज़र रखना"),
        IdiomMatch("make sense", "Be logical or understandable.", "समझ में आना / सही लगना")
    )

    fun detectIdiom(rawText: String): IdiomMatch? {
        val normalized = rawText.trim().lowercase().replace(Regex("\\s+"), " ")
        if (normalized.isBlank()) return null
        return idioms.firstOrNull { normalized.contains(it.phrase) }
    }

    private val prefixes = listOf(
        "un" to "not / उल्टा",
        "re" to "again / फिर से",
        "dis" to "not / opposite",
        "mis" to "wrongly / गलत",
        "pre" to "before / पहले",
        "over" to "too much / ज़्यादा",
        "under" to "too little / कम",
        "non" to "not / बिना",
        "im" to "not / नहीं",
        "in" to "not / inside"
    )

    private val suffixes = listOf(
        "ation" to "process / action",
        "ment" to "state / result",
        "ness" to "quality / गुण",
        "able" to "can be / लायक",
        "ible" to "can be / लायक",
        "less" to "without / बिना",
        "ful" to "full of / से भरा",
        "ous" to "having quality",
        "tion" to "act / state",
        "ly" to "in a way / ढंग से",
        "er" to "one who does / वाला",
        "or" to "one who does / वाला"
    )

    /**
     * Breaks longer English words into recognizable prefix / root / suffix parts
     * to help learners decode unfamiliar words naturally.
     */
    fun analyzeRoots(rawWord: String): List<RootPart> {
        val w = rawWord.trim().lowercase().trim('-', '\'', '’', '.', ',', '!', '?')
        if (w.length < 6 || w.contains(' ')) return emptyList()

        var remaining = w
        var foundPrefix: RootPart? = null
        var foundSuffix: RootPart? = null

        for ((pre, hint) in prefixes) {
            if (remaining.startsWith(pre) && remaining.length - pre.length >= 4) {
                foundPrefix = RootPart("$pre-", "prefix", hint)
                remaining = remaining.removePrefix(pre)
                break
            }
        }
        for ((suf, hint) in suffixes) {
            if (remaining.endsWith(suf) && remaining.length - suf.length >= 3) {
                foundSuffix = RootPart("-$suf", "suffix", hint)
                remaining = remaining.removeSuffix(suf)
                break
            }
        }

        if (foundPrefix == null && foundSuffix == null) return emptyList()

        return buildList {
            foundPrefix?.let { add(it) }
            add(RootPart(remaining, "root", "main word"))
            foundSuffix?.let { add(it) }
        }
    }

    /**
     * Determines how many leading characters to bold in Bionic Reading mode.
     */
    fun bionicBoldCount(wordLength: Int): Int {
        return when {
            wordLength <= 1 -> 0
            wordLength <= 3 -> 1
            wordLength <= 5 -> 2
            wordLength <= 8 -> 3
            else -> 4
        }
    }

    enum class WordLevel { EASY, MEDIUM, HARD }

    // Core high-frequency everyday English words (CEFR A1-A2).
    // Even long ones like "something", "afternoon", "understand" are EASY and should NOT be hinted.
    private val easyWords = setOf(
        "about", "above", "across", "actually", "after", "afternoon", "again", "against",
        "almost", "alone", "along", "already", "also", "although", "always", "among",
        "animal", "another", "answer", "answered", "anyone", "anything", "anywhere", "apple",
        "april", "around", "asked", "august", "autumn", "away", "baby", "back", "bad",
        "ball", "bank", "bath", "bathroom", "beautiful", "became", "because", "become",
        "bedroom", "been", "before", "began", "begin", "behind", "believe", "believed",
        "below", "beside", "best", "better", "between", "bigger", "biggest", "billion",
        "bird", "black", "blue", "board", "boat", "body", "book", "books", "born", "both",
        "bottle", "bought", "boys", "bread", "break", "breakfast", "bridge", "bright",
        "bring", "brother", "brought", "brown", "build", "building", "built", "busy",
        "butter", "call", "called", "calling", "came", "camera", "care", "careful",
        "carefully", "carry", "carrying", "case", "castle", "catch", "center", "centre",
        "chair", "chance", "change", "changed", "chapter", "cheap", "check", "chicken",
        "child", "children", "church", "city", "class", "clean", "clear", "clearly",
        "close", "closed", "closer", "clothes", "cloud", "club", "coat", "coffee", "cold",
        "color", "colour", "come", "comes", "coming", "common", "company", "computer",
        "cook", "cool", "copy", "corner", "cost", "could", "couldn", "count", "country",
        "course", "cover", "covered", "cross", "crying", "dark", "date", "daughter",
        "days", "dead", "deal", "dear", "december", "decide", "decided", "deep", "deeply",
        "desk", "didn", "different", "dinner", "direction", "dirty", "distance", "doctor",
        "does", "doesn", "doing", "done", "door", "doors", "down", "draw", "dream",
        "dress", "drink", "drinking", "drive", "driver", "driving", "drop", "dropped",
        "drove", "during", "each", "early", "earlier", "ears", "earth", "east", "easy",
        "eating", "eight", "either", "eleven", "else", "empty", "english", "enjoy",
        "enough", "enter", "entered", "evening", "ever", "every", "everyone", "everything",
        "example", "face", "fact", "fall", "falling", "family", "farm", "fast", "father",
        "february", "feel", "feeling", "feels", "feet", "fell", "felt", "fifth", "fifty",
        "fight", "fill", "final", "finally", "find", "finding", "fine", "finger", "finish",
        "finished", "fire", "first", "fish", "five", "floor", "flower", "follow", "followed",
        "food", "foot", "forest", "forget", "forgot", "forgotten", "form", "forty",
        "found", "four", "fourth", "friday", "friend", "friends", "from", "front", "fruit",
        "full", "funny", "future", "game", "garden", "gave", "general", "getting", "girl",
        "girls", "give", "given", "giving", "glad", "glass", "goes", "going", "gold",
        "gone", "good", "goodbye", "grandmother", "grandfather", "gray", "great", "green",
        "grey", "ground", "group", "grow", "growing", "guess", "hair", "half", "hand",
        "hands", "happen", "happened", "happy", "hard", "hate", "hated", "have", "having",
        "head", "health", "hear", "heard", "heart", "heavy", "held", "hello", "help",
        "helped", "here", "herself", "high", "himself", "history", "hold", "holding",
        "home", "hope", "hoped", "hospital", "hotel", "hour", "hours", "house", "however",
        "hundred", "hungry", "hurry", "hurt", "idea", "important", "inside", "instead",
        "into", "island", "january", "join", "joined", "juice", "july", "jump", "june",
        "just", "keep", "kept", "kids", "kind", "king", "kitchen", "knew", "know", "knowing",
        "known", "lake", "land", "language", "large", "last", "late", "later", "laugh",
        "laughed", "laughing", "learn", "learned", "learning", "least", "leave", "leaving",
        "left", "legs", "less", "lesson", "letter", "level", "life", "lift", "light",
        "like", "liked", "line", "lines", "list", "listen", "little", "live", "lived",
        "living", "long", "longer", "look", "looked", "looking", "looks", "lose", "lost",
        "lots", "loud", "love", "loved", "loving", "luck", "lucky", "lunch", "made",
        "main", "make", "making", "many", "march", "market", "marry", "matter", "maybe",
        "mean", "means", "meat", "meet", "meeting", "middle", "might", "mile", "milk",
        "million", "mind", "mine", "minute", "minutes", "miss", "missed", "modern",
        "moment", "monday", "money", "month", "months", "moon", "more", "morning", "most",
        "mother", "mountain", "mouth", "move", "moved", "moving", "much", "music", "must",
        "myself", "name", "named", "natural", "near", "nearly", "neck", "need", "needed",
        "never", "news", "next", "nice", "night", "nine", "nobody", "noise", "none",
        "normal", "north", "nose", "nothing", "november", "number", "october", "office",
        "often", "okay", "once", "only", "open", "opened", "opening", "orange", "order",
        "other", "others", "ours", "ourselves", "outside", "over", "page", "pages", "paid",
        "pain", "paint", "paper", "parent", "parents", "park", "part", "party", "pass",
        "passed", "past", "path", "people", "perfect", "period", "person", "phone", "photo",
        "pick", "picked", "picture", "piece", "pink", "place", "plan", "plane", "plant",
        "play", "played", "playing", "please", "pocket", "point", "police", "poor",
        "popular", "possible", "power", "present", "pretty", "price", "print", "problem",
        "public", "pull", "pulled", "push", "pushed", "putting", "queen", "question",
        "quick", "quickly", "quiet", "quietly", "rain", "raining", "raise", "reached",
        "read", "reading", "ready", "real", "really", "reason", "remember", "remembered",
        "rest", "return", "rice", "rich", "ride", "right", "ring", "rise", "river", "road",
        "rock", "room", "round", "rule", "running", "safe", "said", "salt", "same",
        "saturday", "save", "saved", "saying", "says", "school", "seat", "second", "seen",
        "self", "sell", "send", "sent", "september", "serious", "serve", "seven", "shall",
        "shape", "share", "ship", "shirt", "shoes", "shop", "short", "shot", "should",
        "shouldn", "show", "showed", "shown", "shut", "sick", "side", "sign", "silver",
        "simple", "since", "sing", "single", "sister", "sitting", "size", "skin", "sleep",
        "sleeping", "slept", "slow", "slowly", "small", "smaller", "smallest", "smile",
        "smiled", "smiling", "smoke", "snow", "soft", "softly", "sold", "some", "someone",
        "something", "sometimes", "somewhere", "song", "soon", "sorry", "sort", "sound",
        "south", "space", "speak", "special", "spend", "spent", "spoke", "sport", "spring",
        "stand", "star", "start", "started", "state", "station", "stay", "stayed", "step",
        "still", "stone", "stood", "stop", "stopped", "store", "story", "street", "strong",
        "student", "study", "such", "sudden", "suddenly", "sugar", "summer", "sunday",
        "sunny", "super", "sure", "sweet", "swim", "system", "table", "take", "taken",
        "taking", "talk", "talked", "talking", "tall", "taste", "teach", "teacher", "team",
        "teeth", "tell", "telling", "tenth", "term", "test", "than", "thank", "thanks",
        "that", "their", "them", "themselves", "then", "there", "these", "they", "thick",
        "thin", "thing", "things", "think", "thinking", "third", "thirty", "this", "those",
        "though", "thought", "thousand", "three", "through", "throw", "thursday", "ticket",
        "time", "times", "tiny", "tired", "today", "together", "told", "tomorrow", "tonight",
        "took", "touch", "toward", "towards", "town", "train", "travel", "tree", "trees",
        "tried", "trip", "true", "truly", "tuesday", "turn", "turned", "turning", "twelve",
        "twenty", "twice", "type", "types", "uncle", "under", "understand", "understood",
        "unit", "until", "upon", "used", "using", "usual", "usually", "very", "view",
        "village", "visit", "voice", "wait", "waited", "waiting", "wake", "walk", "walked",
        "walking", "wall", "want", "wanted", "warm", "wash", "wasn", "watch", "watched",
        "water", "wave", "ways", "weak", "wear", "wearing", "weather", "wednesday", "week",
        "weeks", "welcome", "well", "went", "were", "west", "what", "when", "where",
        "whether", "which", "while", "white", "whole", "whom", "whose", "wide", "wife",
        "wild", "will", "wind", "window", "wine", "winter", "wish", "with", "within",
        "without", "woke", "woman", "women", "wonder", "wonderful", "wood", "word", "words",
        "work", "worked", "working", "world", "worry", "worse", "worst", "worth", "would",
        "wouldn", "write", "writing", "written", "wrong", "wrote", "year", "years", "yellow",
        "yesterday", "young", "your", "yourself", "zero",
        // Essential 3-4 letter function words, pronouns, auxiliaries, and everyday vocabulary
        "the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "had",
        "her", "was", "one", "our", "out", "day", "get", "has", "him", "his", "how",
        "man", "new", "now", "old", "see", "two", "way", "who", "boy", "did", "its",
        "let", "put", "say", "she", "too", "use", "car", "bed", "box", "cut", "dad",
        "dog", "dry", "eat", "end", "eye", "eyes", "far", "few", "fly", "fun", "god",
        "got", "gun", "guy", "hat", "hit", "hot", "job", "key", "kid", "law", "lay",
        "leg", "lie", "lip", "lot", "low", "map", "may", "men", "met", "mom", "mrs",
        "nor", "off", "own", "pay", "red", "run", "ran", "sat", "saw", "set", "sir",
        "sit", "six", "sky", "son", "sun", "ten", "top", "try", "war", "wet", "why",
        "win", "yes", "yet", "ask", "big", "cup", "cat", "pen", "bag", "bus", "ice",
        "art", "film", "tea", "hair", "arm", "arms", "ear", "ears", "lock", "mark",
        "spot", "calm", "huge", "back", "been", "onto", "also", "even", "both", "each",
        "else", "none", "whom", "thus", "once", "near", "soon", "late", "calm", "warm",
        "heat", "dust", "bone", "soul", "fear", "sad", "mad", "raw", "per", "via",
        "ago", "sir", "pal", "bit", "air", "age", "act", "add", "bad", "bar", "bay",
        "buy", "die", "dig", "fit", "fix", "gas", "hid", "hug", "ill", "jam", "joy",
        "lap", "led", "log", "mad", "mix", "mud", "net", "nod", "nut", "odd", "oil",
        "pan", "pet", "pie", "pin", "pop", "pot", "raw", "row", "rub", "sad", "shy",
        "sin", "sip", "sum", "tag", "tax", "tie", "tip", "toe", "toy", "van", "whoa",
        // Everyday A2/early-B1 words to keep Inline Hindi Hints focused on genuinely unfamiliar words
        "somebody", "anybody", "everybody", "easily", "purple", "trouble", "caught",
        "broken", "talking", "appear", "appeared", "mention", "mentioned", "silence",
        "silent", "criminal", "criminals", "travel", "traveled", "travelled", "express",
        "expression", "several", "driver", "provide", "provided", "entrance", "wedding",
        "flash", "flashing", "blood", "bloody", "bleeding", "nod", "nodded", "nodding",
        "routine", "deserve", "deserved", "student", "drunk", "pair", "guys", "bone",
        "bones", "lips", "rainwater", "steering", "wheel", "wallet", "cash", "earn",
        "money", "client", "clients", "messing", "muscle", "jacket", "memory", "chance",
        "heart", "head", "weight", "held", "holding", "standing", "behind", "beside",
        "around", "across", "before", "after", "already", "always", "never", "again",
        "between", "because", "without", "towards", "against", "something", "everything",
        "anything", "nothing", "nobody", "someone", "everyone", "anyone", "tomorrow",
        "yesterday", "tonight", "today", "evening", "morning", "night", "minute", "minutes",
        "hour", "hours", "week", "weeks", "month", "months", "year", "years", "home",
        "house", "room", "door", "window", "street", "road", "alley", "city", "town",
        "coast", "dangerous", "communication", "messed", "worn", "split", "warehouse",
        "concrete", "cracked", "ribs"
    )

    // Genuine literary / advanced words (CEFR C1-C2 / challenging novel vocabulary),
    // INCLUDING short hard words like "glib", "grim", "wry", "taut", "aloof", "curt".
    private val hardWords = setOf(
        "acrid", "aloof", "ambiguous", "apathy", "apprehension", "ardent", "astute",
        "austere", "balk", "bleak", "blight", "blunt", "brash", "brisk", "brood", "callous",
        "candid", "cautious", "chide", "clench", "coerce", "concise", "condescend", "convey",
        "cower", "crisp", "crouch", "cryptic", "curt", "cynical", "daunt", "deceive", "deft",
        "despair", "desperate", "dingy", "disdain", "dismal", "dour", "drab", "dread",
        "dubious", "dwindle", "elude", "eloquent", "eminent", "endure", "enigma", "ephemeral",
        "erratic", "evade", "exquisite", "falter", "feeble", "feint", "fervent", "fickle",
        "flinch", "foe", "forlorn", "frail", "frantic", "frown", "furtive", "gaunt", "ghastly",
        "glib", "glimpse", "gloom", "gnaw", "grave", "grim", "grudge", "guile", "haggard",
        "harsh", "haughty", "heed", "heinous", "hesitate", "hoarse", "hollow", "humbug",
        "imminent", "impassive", "impulsive", "indignant", "inexorable", "innate", "insolent",
        "intrepid", "ire", "jaunty", "jolt", "keen", "languid", "leer", "lethargic", "linger",
        "loathe", "lofty", "lucid", "lull", "luminous", "lurk", "malice", "mar", "meager",
        "meek", "melancholy", "menace", "merely", "mirth", "morose", "mournful", "murky",
        "murmur", "naive", "nemesis", "nimble", "noxious", "oblivious", "obscure", "ominous",
        "opaque", "oppress", "palpable", "paradox", "parched", "pensive", "peril", "perish",
        "persistent", "perverse", "petty", "pious", "placid", "plaintive", "poignant",
        "pompous", "ponder", "pragmatic", "precarious", "prickled", "profound", "prowl",
        "prudent", "quell", "quiver", "rancor", "rash", "reckon", "recoil", "reek", "relent",
        "reluctant", "remorse", "reproach", "repulse", "resent", "resilient", "resilience",
        "resolute", "reticent", "revere", "rigid", "ruthless", "scant", "scorn", "scowl",
        "scrutinize", "seep", "serene", "sever", "shrewd", "shrug", "sigh", "sinister",
        "skeptical", "smug", "snarl", "sneer", "solemn", "solitude", "somber", "sombre",
        "spite", "spurn", "stark", "stoic", "stolid", "stern", "strife", "stumble", "subdue",
        "subtle", "sullen", "sunder", "superficial", "suppress", "surmise", "suspicious",
        "tactful", "tainted", "taunt", "taut", "tedious", "tenuous", "tepid", "terse",
        "thwart", "timid", "torment", "trite", "trudge", "turmoil", "uncanny", "unfamiliar",
        "unruly", "urbane", "vague", "vain", "valor", "vanish", "vehement", "venerable",
        "vex", "vicious", "vigilant", "vilify", "vindicate", "vivid", "volatile", "wane",
        "wary", "weary", "wince", "wistful", "wither", "wrath", "wry", "yearn", "zeal"
    )

    private val academicSuffixes = listOf(
        "ology", "esque", "phobia", "phile", "itous", "uous", "ious", "eous",
        "ation", "ition", "ment", "ance", "ence", "ism", "ity", "ive", "tude", "osis"
    )

    /**
     * Classifies an English word by REAL vocabulary difficulty (not raw character count).
     * - Long everyday words like "something" or "afternoon" -> EASY
     * - Short literary/rare words like "grim", "wry", "aloof", "curt" -> HARD
     */
    fun wordLevel(rawWord: String): WordLevel {
        val w = rawWord.trim().lowercase().trim('-', '\'', '’', '.', ',', '!', '?', ';', ':', '"')
        if (w.length < 3 || !w.all { it.isLetter() }) return WordLevel.EASY
        if (w in easyWords) return WordLevel.EASY
        if (w in hardWords) return WordLevel.HARD

        // Simple stem check against easyWords so plural/past/ing forms of easy words stay EASY
        val easyStems = listOf(
            if (w.endsWith("ies") && w.length > 4) w.dropLast(3) + "y" else "",
            if (w.endsWith("es") && w.length > 4) w.dropLast(2) else "",
            if (w.endsWith("s") && w.length > 3) w.dropLast(1) else "",
            if (w.endsWith("ing") && w.length > 5) w.dropLast(3) else "",
            if (w.endsWith("ing") && w.length > 5) w.dropLast(3) + "e" else "",
            if (w.endsWith("ed") && w.length > 4) w.dropLast(2) else "",
            if (w.endsWith("ed") && w.length > 4) w.dropLast(1) else "",
            if (w.endsWith("ly") && w.length > 4) w.dropLast(2) else ""
        )
        if (easyStems.any { it.isNotEmpty() && it in easyWords }) return WordLevel.EASY
        if (easyStems.any { it.isNotEmpty() && it in hardWords }) return WordLevel.HARD

        // Never treat unknown 3-letter words as hints unless explicitly listed in hardWords
        if (w.length <= 3) return WordLevel.EASY

        if (academicSuffixes.any { w.endsWith(it) } && w.length >= 6) return WordLevel.HARD
        return WordLevel.MEDIUM
    }

    /**
     * Decides whether a word should be shown as an inline hint / pre-read key word
     * for the learner's selected level (BEGINNER / INTERMEDIATE / ADVANCED).
     */
    fun shouldShowHintForLevel(rawWord: String, learnerLevelName: String): Boolean {
        return when (wordLevel(rawWord)) {
            WordLevel.EASY -> false
            WordLevel.MEDIUM -> learnerLevelName == "BEGINNER"
            WordLevel.HARD -> true
        }
    }

    /**
     * Estimates reading difficulty for a chapter or book snippet based on actual
     * vocabulary difficulty distribution (not raw word length).
     */
    fun estimateDifficulty(text: String): String {
        val words = text.split(Regex("\\s+"))
            .map { it.trim('.', ',', '!', '?', ';', ':', '"', '“', '”', '‘', '’', '\'') }
            .filter { it.length >= 3 && it.all { c -> c.isLetter() } }
        if (words.size < 10) return "Easy"

        val hardRatio = words.count { wordLevel(it) == WordLevel.HARD }.toDouble() / words.size
        val nonEasyRatio = words.count { wordLevel(it) != WordLevel.EASY }.toDouble() / words.size
        return when {
            hardRatio >= 0.06 || nonEasyRatio >= 0.38 -> "Hard"
            hardRatio >= 0.025 || nonEasyRatio >= 0.22 -> "Medium"
            else -> "Easy"
        }
    }

    private val commonStopWords = setOf(
        "chapter", "story", "author", "prologue", "epilogue", "pages"
    )

    /**
     * Picks up to [limit] genuinely difficult unique words from chapter text that exist
     * in our dictionary map (prioritizing HARD over MEDIUM words, never EASY words).
     */
    fun extractPreReadKeywords(
        chapterText: String,
        offlineDict: Map<String, DictionaryResult>,
        limit: Int = 10
    ): List<DictionaryResult> {
        val tokens = chapterText.lowercase()
            .split(Regex("[^a-zA-Z]+"))
            .filter { it.length >= 3 && it !in commonStopWords && wordLevel(it) != WordLevel.EASY }
            .distinct()

        return tokens
            .mapNotNull { word ->
                offlineDict[word]?.let { Triple(word, wordLevel(word), it) }
            }
            .sortedWith(
                compareByDescending<Triple<String, WordLevel, DictionaryResult>> { it.second == WordLevel.HARD }
                    .thenBy { it.first }
            )
            .distinctBy { it.third.word.lowercase() }
            .take(limit)
            .map { it.third }
    }

    /**
     * Simple Spaced Repetition scheduling (SM-2 inspired) for Vocabulary Flashcards.
     */
    fun computeNextReview(
        currentMastery: Int,
        rating: ReviewRating,
        nowMs: Long = System.currentTimeMillis()
    ): ReviewSchedule {
        val dayMs = 24L * 60L * 60L * 1000L
        return when (rating) {
            ReviewRating.HARD -> ReviewSchedule(
                masteryLevel = 1,
                nextReviewAt = nowMs + (10L * 60L * 1000L) // 10 minutes
            )
            ReviewRating.GOOD -> {
                val nextLevel = (currentMastery + 1).coerceAtMost(2)
                val intervalDays = if (nextLevel == 1) 1L else 3L
                ReviewSchedule(
                    masteryLevel = nextLevel,
                    nextReviewAt = nowMs + (intervalDays * dayMs)
                )
            }
            ReviewRating.EASY -> {
                val nextLevel = (currentMastery + 1).coerceAtLeast(2).coerceAtMost(3)
                val intervalDays = if (nextLevel >= 3) 14L else 7L
                ReviewSchedule(
                    masteryLevel = nextLevel,
                    nextReviewAt = nowMs + (intervalDays * dayMs)
                )
            }
        }
    }

    fun splitIntoSentences(text: String): List<String> {
        return text.replace(Regex("\\s+"), " ")
            .split(Regex("(?<=[.!?।])\\s+"))
            .map { it.trim() }
            .filter { it.length >= 3 }
    }

    /**
     * Produces a stable normalized key for matching English paragraphs between
     * Kotlin (EpubParser) and WebView DOM even when inline Hindi glosses, bionic
     * bold tags, drop caps, or smart punctuation are present.
     */
    fun paragraphKey(raw: String): String {
        return raw.lowercase()
            .replace(Regex("[^a-z0-9]"), "")
            .take(45)
    }

    /**
     * Extracts the sentence inside [fullText] that contains [target] (case-insensitive),
     * preferring whole-word boundary matches so "grave" never matches "gravel",
     * bounded cleanly to [maxLen] characters around [target].
     */
    fun extractContainingSentence(fullText: String, target: String, maxLen: Int = 260): String {
        val cleanFull = fullText.replace(Regex("\\s+"), " ").trim()
        val cleanTarget = target.trim()
        if (cleanFull.isEmpty()) return ""
        if (cleanTarget.isEmpty()) return cleanFull.take(maxLen)

        val sentences = splitIntoSentences(cleanFull)
        val wordRegex = if (Regex("^[A-Za-z0-9]+$").matches(cleanTarget)) {
            Regex("\\b${Regex.escape(cleanTarget)}\\b", RegexOption.IGNORE_CASE)
        } else null
        val match = (if (wordRegex != null) sentences.firstOrNull { wordRegex.containsMatchIn(it) } else null)
            ?: sentences.firstOrNull { it.contains(cleanTarget, ignoreCase = true) }
        if (match != null) {
            return if (match.length <= maxLen) match else trimAroundTarget(match, cleanTarget, maxLen)
        }
        return if (cleanFull.length <= maxLen) cleanFull else trimAroundTarget(cleanFull, cleanTarget, maxLen)
    }

    internal fun trimAroundTarget(text: String, target: String, maxLen: Int): String {
        val idx = text.indexOf(target, ignoreCase = true)
        if (idx < 0) return text.take(maxLen).trim()
        val half = ((maxLen - target.length) / 2).coerceAtLeast(24)
        var start = (idx - half).coerceAtLeast(0)
        var end = (idx + target.length + half).coerceAtMost(text.length)
        if (start > 0) {
            val sp = text.indexOf(' ', start)
            if (sp in start until idx) start = sp + 1
        }
        if (end < text.length) {
            val sp = text.lastIndexOf(' ', end)
            if (sp > idx + target.length) end = sp
        }
        return text.substring(start, end).trim()
    }
}
