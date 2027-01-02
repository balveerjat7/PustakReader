package com.pustak.reader.data.book

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

enum class DiscoverListGroup(val label: String) {
    RANKED_LISTS("Lists"),
    GENRES("Genres")
}

data class DiscoverListDef(
    val id: String,
    val title: String,
    val subtitle: String,
    val group: DiscoverListGroup,
    val endpointPath: String
)

data class DownloadSourceOption(
    val id: String,
    val title: String,
    val author: String,
    val sourceLabel: String, // e.g. "Project Gutenberg" or "Internet Archive"
    val formatLabel: String, // "EPUB" or "PDF"
    val downloadUrl: String,
    val fallbackUrls: List<String> = emptyList(),
    val expectedSha256: String? = null
)

data class DiscoverBookItem(
    val workKey: String,
    val title: String,
    val author: String,
    val firstPublishYear: Int? = null,
    val coverId: Int? = null,
    val editionCount: Int = 0,
    val ratingAverage: Float? = null,
    val iaIdentifier: String? = null,
    val isPublicDomain: Boolean = false
) {
    fun coverUrl(size: String = "M"): String? {
        return coverId?.takeIf { it > 0 }?.let {
            "https://covers.openlibrary.org/b/id/$it-$size.jpg"
        }
    }

    fun openLibraryUrl(): String {
        val clean = workKey.trim().removePrefix("/")
        return if (clean.isNotBlank()) "https://openlibrary.org/$clean"
        else "https://openlibrary.org/search?q=${URLEncoder.encode(title, "UTF-8")}"
    }
}

/**
 * Fetches live ranked lists ("Best Books Ever", "Books Everyone Should Read",
 * "Best of the 20th Century", Trending, Award Winners) and genre catalogues
 * directly from Open Library's official public JSON APIs, with a 24-hour disk cache.
 * Zero book lists are hardcoded inside the app.
 */
object OpenLibraryDiscoverRepository {

    private const val API_BASE = "https://openlibrary.org"
    private const val CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    val RANKED_LISTS: List<DiscoverListDef> = listOf(
        // Popular & Trending
        DiscoverListDef(
            id = "best_ever",
            title = "Best Books Ever",
            subtitle = "All-time most popular & beloved books",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/trending/forever.json?limit=30"
        ),
        DiscoverListDef(
            id = "trending_daily",
            title = "Trending Today",
            subtitle = "What readers are opening right now",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/trending/daily.json?limit=30"
        ),
        DiscoverListDef(
            id = "trending_weekly",
            title = "Trending This Week",
            subtitle = "Top books this week",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/trending/weekly.json?limit=30"
        ),
        DiscoverListDef(
            id = "trending_monthly",
            title = "Trending This Month",
            subtitle = "Most read over the past 30 days",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/trending/monthly.json?limit=30"
        ),
        DiscoverListDef(
            id = "trending_yearly",
            title = "Top This Year",
            subtitle = "Most popular over the past 12 months",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/trending/yearly.json?limit=30"
        ),

        // Must-Read & All-Time Greats
        DiscoverListDef(
            id = "everyone_should_read",
            title = "Everyone Should Read",
            subtitle = "Top-rated classics & essential reads",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:classics&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "most_published_ever",
            title = "Most Published Ever",
            subtitle = "Books with the most editions worldwide",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:fiction&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "best_19th_century",
            title = "Best of 19th Century",
            subtitle = "Iconic books published 1801–1900",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=first_publish_year:[1801+TO+1900]&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "best_20th_century",
            title = "Best of 20th Century",
            subtitle = "Defining books published 1901–2000",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=first_publish_year:[1901+TO+2000]&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "best_21st_century",
            title = "Best of 21st Century",
            subtitle = "Most widely published modern books (2001+)",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=first_publish_year:[2001+TO+2026]&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "golden_era_1950_1999",
            title = "Modern Classics (1950–1999)",
            subtitle = "Influential mid-to-late 20th century reads",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=first_publish_year:[1950+TO+1999]+AND+subject:fiction&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_2010s",
            title = "Best of the 2010s",
            subtitle = "Top-rated books published 2010–2019",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=first_publish_year:[2010+TO+2019]&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_2020s",
            title = "Top Recent Releases (2020+)",
            subtitle = "Highest-rated recent books",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=first_publish_year:[2020+TO+2026]&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "ancient_epics",
            title = "Ancient Classics & Epics",
            subtitle = "Mythology, antiquity & timeless epics",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:epic_poetry+OR+subject:classical_literature&sort=editions&limit=30"
        ),

        // Prestigious Awards & Honors
        DiscoverListDef(
            id = "award_winners",
            title = "Pulitzer Prize Winners",
            subtitle = "Pulitzer & acclaimed literary works",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:pulitzer_prize&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "nobel_laureates",
            title = "Nobel Prize Literature",
            subtitle = "Works associated with Nobel laureates",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:nobel_prize&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "booker_prize",
            title = "Booker Prize Picks",
            subtitle = "Critically acclaimed literary fiction",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:booker_prize&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "hugo_nebula",
            title = "Hugo & Nebula Sci-Fi",
            subtitle = "Award-winning science fiction & fantasy",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:hugo_award+OR+subject:nebula_award&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "newbery_medal",
            title = "Newbery & Kids Classics",
            subtitle = "Award-winning easy English reads",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:newbery_medal&sort=rating&limit=30"
        ),

        // Curated Themes & Moods
        DiscoverListDef(
            id = "world_classics",
            title = "World Classics",
            subtitle = "Most translated classic literature",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:classic_literature&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "indian_literature",
            title = "Indian Literature & Authors",
            subtitle = "Top books from & about India",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:indian_literature+OR+subject:india_fiction&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "best_english_learners",
            title = "Easy Reads & Fables",
            subtitle = "Accessible stories great for English learners",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:fables+OR+subject:fairy_tales&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "best_short_stories",
            title = "Best Short Stories",
            subtitle = "Great bite-sized reads & collections",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:short_stories&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "must_read_nonfiction",
            title = "Must-Read Non-Fiction",
            subtitle = "Top-rated ideas, history & science",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:nonfiction&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_mystery_detective",
            title = "Best Mystery & Detective",
            subtitle = "Top-rated whodunits & crime fiction",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:detective_and_mystery_stories&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_thrillers",
            title = "Page-Turner Thrillers",
            subtitle = "Gripping suspense & espionage novels",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:thrillers&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_dystopian",
            title = "Dystopian & Thought-Provoking",
            subtitle = "Classic & modern dystopian worlds",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:dystopian_fiction+OR+subject:dystopias&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_coming_of_age",
            title = "Coming of Age",
            subtitle = "Unforgettable growing-up stories",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:coming_of_age&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_epic_fantasy",
            title = "Epic Fantasy Worlds",
            subtitle = "Highest-rated fantasy sagas & series",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:fantasy_fiction&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_biographies",
            title = "Inspiring Biographies",
            subtitle = "Lives of remarkable people",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:biography&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_self_improvement",
            title = "Self-Growth & Habits",
            subtitle = "Top-rated productivity & mindset books",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:self-improvement+OR+subject:personal_growth&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_stoicism_philosophy",
            title = "Philosophy & Stoicism",
            subtitle = "Timeless wisdom on life & meaning",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:stoicism+OR+subject:ancient_philosophy&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "best_psychology",
            title = "Mind & Psychology",
            subtitle = "Understanding human behavior & decisions",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:psychology&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_business_economics",
            title = "Business & Money",
            subtitle = "Investing, leadership & strategy classics",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:business+OR+subject:economics&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_science_cosmos",
            title = "Science & Universe",
            subtitle = "Popular science, physics & evolution",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:popular_science+OR+subject:astronomy&sort=rating&limit=30"
        ),
        DiscoverListDef(
            id = "best_world_history",
            title = "World History Picks",
            subtitle = "Books explaining civilizations & eras",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:world_history&sort=rating&limit=30"
        ),
        // Goodreads-style Popular Lists (live via Open Library API)
        DiscoverListDef(
            id = "gr_1001_books",
            title = "1001 Must-Read Books",
            subtitle = "Iconic novels to read in a lifetime",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:classic_literature+OR+subject:world_literature&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_booktok_viral",
            title = "Viral & BookTok Hits",
            subtitle = "Most talked-about modern romance & fantasy",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:contemporary_romance+OR+subject:young_adult_fiction&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_best_romance",
            title = "Best Romance Novels",
            subtitle = "Fan-favorite love stories & rom-coms",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:romance&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_psych_thriller",
            title = "Psychological Thrillers",
            subtitle = "Twisty, gripping mind-game suspense",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:psychological_thriller+OR+subject:psychological_fiction&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_cozy_mystery",
            title = "Cozy Mysteries",
            subtitle = "Lighthearted whodunits & clever sleuths",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:cozy_mystery+OR+subject:detective_fiction&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_dark_fantasy",
            title = "Dark Fantasy & Magic",
            subtitle = "Grimdark realms, sorcery & epic quests",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:dark_fantasy+OR+subject:high_fantasy&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_historical_romance",
            title = "Historical Romance",
            subtitle = "Regency, Victorian & period love stories",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:historical_romance+OR+subject:regency&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_literary_fiction",
            title = "Best Literary Fiction",
            subtitle = "Acclaimed character-driven storytelling",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:literary_fiction&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_space_opera",
            title = "Space Opera & Cyberpunk",
            subtitle = "Galactic empires & neon futures",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:space_opera+OR+subject:cyberpunk&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_true_crime",
            title = "Best True Crime",
            subtitle = "Gripping real-life investigations",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:true_crime&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_memoirs",
            title = "Best Memoirs & Essays",
            subtitle = "Unforgettable true personal stories",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:memoir+OR+subject:personal_narratives&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_gothic_classics",
            title = "Gothic & Haunted Classics",
            subtitle = "Moody castles, ghosts & dark romance",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:gothic_fiction&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "gr_russian_classics",
            title = "Russian Literature",
            subtitle = "Tolstoy, Dostoevsky, Chekhov & more",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:russian_fiction+OR+subject:russian_literature&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "gr_british_classics",
            title = "British Classics",
            subtitle = "Austen, Dickens, Brontë & Orwell",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:english_fiction+OR+subject:english_literature&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "gr_american_classics",
            title = "American Classics",
            subtitle = "Twain, Fitzgerald, Hemingway & more",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:american_fiction+OR+subject:american_literature&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "gr_french_classics",
            title = "French Classics",
            subtitle = "Hugo, Dumas, Camus & Verne",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:french_fiction+OR+subject:french_literature&sort=editions&limit=30"
        ),
        DiscoverListDef(
            id = "gr_japanese_lit",
            title = "Japanese Literature",
            subtitle = "Beloved novels from Japan",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:japanese_fiction+OR+subject:japanese_literature&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_productivity",
            title = "Productivity & Focus",
            subtitle = "Deep work, habits & peak performance",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:productivity+OR+subject:time_management&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_mindfulness",
            title = "Mental Health & Mindfulness",
            subtitle = "Calm, resilience & emotional wellbeing",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:mindfulness+OR+subject:mental_health&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_startups",
            title = "Entrepreneurship & Startups",
            subtitle = "Building companies & leadership lessons",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:entrepreneurship+OR+subject:startups&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_war_military",
            title = "War & Military History",
            subtitle = "Epic conflicts & historical accounts",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:military_history+OR+subject:world_war&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_myth_retellings",
            title = "Mythology & Retellings",
            subtitle = "Legends reimagined for modern readers",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:mythology+OR+subject:greek_mythology&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_graphic_manga",
            title = "Graphic Novels & Manga",
            subtitle = "Top-rated comics & manga series",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:graphic_novels+OR+subject:manga&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_women_voices",
            title = "Feminist & Women's Voices",
            subtitle = "Influential books by & about women",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:feminism+OR+subject:women_authors&sort=readinglog&limit=30"
        ),
        DiscoverListDef(
            id = "gr_middle_grade",
            title = "Middle Grade Adventures",
            subtitle = "Fun, easy-reading adventures & magic",
            group = DiscoverListGroup.RANKED_LISTS,
            endpointPath = "/search.json?q=subject:juvenile_fiction&sort=readinglog&limit=30"
        )
    )

    val GENRE_LISTS: List<DiscoverListDef> = listOf(
        genre("fiction", "Fiction", "Timeless & contemporary stories"),
        genre("classics", "Classics", "Enduring literary masterpieces"),
        genre("literary_fiction", "Literary Fiction", "Acclaimed character-driven novels"),
        genre("contemporary", "Contemporary", "Modern life & relationships"),
        genre("mystery", "Mystery & Thriller", "Detectives, suspense & whodunits"),
        genre("thrillers", "Psychological Thriller", "Twisty mind-game suspense"),
        genre("crime", "Crime & Detective", "Investigations & noir"),
        genre("true_crime", "True Crime", "Real-life criminal cases"),
        genre("romance", "Romance", "Love stories across eras"),
        genre("historical_romance", "Historical Romance", "Period love & drama"),
        genre("fantasy", "Fantasy", "Magic, epics & imagined worlds"),
        genre("science_fiction", "Science Fiction", "Space, future & speculative tales"),
        genre("dystopian", "Dystopian", "Alternate societies & survival"),
        genre("horror", "Horror", "Supernatural & chilling reads"),
        genre("gothic_fiction", "Gothic", "Dark, atmospheric classics"),
        genre("historical_fiction", "Historical Fiction", "Stories set in the past"),
        genre("adventure", "Adventure", "Journeys, quests & exploration"),
        genre("young_adult", "Young Adult", "Accessible coming-of-age novels"),
        genre("short_stories", "Short Stories", "Quick, complete narratives"),
        genre("humor", "Humor & Comedy", "Witty, lighthearted & funny reads"),
        genre("drama", "Drama & Plays", "Stage plays & classic theatre"),
        genre("comics", "Comics & Graphic", "Visual storytelling & graphic novels"),
        genre("manga", "Manga", "Japanese comics & series"),
        genre("biography", "Biography", "Real lives & portraits"),
        genre("autobiography", "Autobiography", "First-person life stories"),
        genre("memoir", "Memoir", "Intimate personal narratives"),
        genre("essays", "Essays", "Thoughtful non-fiction prose"),
        genre("self_help", "Self-Help", "Habits, focus & personal growth"),
        genre("philosophy", "Philosophy", "Big questions & classic thinkers"),
        genre("psychology", "Psychology", "Mind, behavior & decisions"),
        genre("history", "History", "Civilizations & turning points"),
        genre("politics", "Politics & Society", "Government, power & ideas"),
        genre("sociology", "Sociology", "Human culture & communities"),
        genre("business", "Business", "Strategy, economics & leadership"),
        genre("economics", "Economics", "Markets, growth & policy"),
        genre("finance", "Finance & Investing", "Money, wealth & markets"),
        genre("science", "Science", "Nature, physics & discovery"),
        genre("astronomy", "Astronomy & Space", "Stars, cosmos & astrophysics"),
        genre("technology", "Technology & AI", "Computing, innovation & future"),
        genre("computer_science", "Programming & CS", "Code, software & algorithms"),
        genre("medicine", "Medicine", "Health science & medical stories"),
        genre("health", "Health & Wellness", "Fitness, nutrition & wellbeing"),
        genre("cooking", "Cooking & Food", "Recipes, culinary & food writing"),
        genre("travel", "Travel", "Journeys, places & cultures"),
        genre("nature", "Nature & Environment", "Wildlife, ecology & planet"),
        genre("religion", "Spirituality & Religion", "Faith, ethics & sacred texts"),
        genre("mythology", "Mythology", "Legends, gods & folklore"),
        genre("art", "Art & Design", "Creativity, painting & aesthetics"),
        genre("architecture", "Architecture", "Buildings, spaces & urban design"),
        genre("photography", "Photography", "Visual essays & camera craft"),
        genre("music", "Music", "Composers, songs & culture"),
        genre("sports", "Sports", "Athletes, games & strategy"),
        genre("parenting", "Parenting & Family", "Raising kids & family life"),
        genre("education", "Education", "Learning, teaching & schools"),
        genre("law", "Law & Justice", "Courts, rights & legal history"),
        genre("gardening", "Gardening", "Plants, soil & home gardens"),
        genre("children", "Children's & Fables", "Easy English stories & classics"),
        genre("poetry", "Poetry", "Verse & classic collections")
    )

    private fun genre(slug: String, title: String, subtitle: String) = DiscoverListDef(
        id = "genre_$slug",
        title = title,
        subtitle = subtitle,
        group = DiscoverListGroup.GENRES,
        endpointPath = "/subjects/$slug.json?limit=30"
    )

    private val coverLock = Any()
    private val coverSemaphore = Semaphore(8)
    private val coverMemoryCache = object : LinkedHashMap<String, Bitmap>(150, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            return size > 150
        }
    }

    const val PAGE_SIZE = 24
    private const val SEARCH_FIELDS = "key,title,author_name,first_publish_year,cover_i,edition_count,ratings_average,ia,public_scan_b,ebook_access"

    /**
     * Converts any Open Library list/genre endpoint path into a fast paginated URL
     * with field projection on `/search.json`.
     *
     * When [freeOnly] or a year range ([yearStart]/[yearEnd]) is provided, this preserves the
     * list's real subject/query (instead of searching the display title text like "Trending Today")
     * and routes through `/search.json` sorted by editions so results are relevant and paginated.
     */
    internal fun buildPaginatedEndpoint(
        endpointPath: String,
        page: Int,
        pageSize: Int = PAGE_SIZE,
        freeOnly: Boolean = false,
        yearStart: Int? = null,
        yearEnd: Int? = null
    ): String {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(10, 100)
        val hasYearFilter = yearStart != null || yearEnd != null

        if (freeOnly || hasYearFilter) {
            val (rawQ, defaultSort) = when {
                endpointPath.startsWith("/search.json") -> {
                    val q = Regex("[?&]q=([^&]+)").find(endpointPath)?.groupValues?.getOrNull(1)
                        ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it.replace("+", " ")) }
                        ?.trim()
                        .orEmpty()
                    val s = Regex("[?&]sort=([^&]+)").find(endpointPath)?.groupValues?.getOrNull(1) ?: "readinglog"
                    q to s
                }
                endpointPath.startsWith("/subjects/") -> {
                    val slug = endpointPath.removePrefix("/subjects/").substringBefore(".json").trim()
                    val q = if (slug.isNotBlank()) "subject:$slug" else "subject:fiction"
                    q to "readinglog"
                }
                endpointPath.contains("forever") -> "readinglog_count:[100 TO *]" to "readinglog"
                endpointPath.contains("daily") -> "currently_reading_count:[1 TO *]" to "currently_reading"
                endpointPath.contains("weekly") -> "want_to_read_count:[10 TO *]" to "want_to_read"
                endpointPath.contains("monthly") -> "subject:fiction" to "rating"
                endpointPath.contains("yearly") -> "first_publish_year:[1950 TO 2027]" to "readinglog"
                else -> "subject:fiction" to "editions"
            }

            val qParts = buildList {
                if (rawQ.isNotBlank()) add("($rawQ)")
                when {
                    yearStart != null && yearEnd != null -> add("first_publish_year:[$yearStart TO $yearEnd]")
                    yearStart != null -> add("first_publish_year:[$yearStart TO 3000]")
                    yearEnd != null -> add("first_publish_year:[0 TO $yearEnd]")
                }
                if (freeOnly) {
                    if (!rawQ.contains("ebook_access:public")) add("ebook_access:public")
                    if (!rawQ.contains("has_fulltext:true")) add("has_fulltext:true")
                }
            }
            val encodedQ = URLEncoder.encode(qParts.joinToString(" AND "), "UTF-8")
            return "/search.json?q=$encodedQ&sort=$defaultSort&fields=$SEARCH_FIELDS&limit=$safeSize&page=$safePage"
        }

        // Open Library /trending/*.json endpoints ignore offset and cap at ~50 unique books.
        // Give each trending window its own distinct paginated /search.json continuation so
        // scrolling past 50 keeps loading fresh, relevant books without stalling or repeating.
        if (endpointPath.startsWith("/trending/") && safePage > 1) {
            val (q, sort) = when {
                endpointPath.contains("forever") -> "readinglog_count:[100 TO *]" to "readinglog"
                endpointPath.contains("daily") -> "currently_reading_count:[1 TO *]" to "currently_reading"
                endpointPath.contains("weekly") -> "want_to_read_count:[10 TO *]" to "want_to_read"
                endpointPath.contains("monthly") -> "subject:fiction" to "rating"
                endpointPath.contains("yearly") -> "first_publish_year:[2024 TO 2027]" to "readinglog"
                else -> "subject:fiction" to "readinglog"
            }
            val encodedQ = URLEncoder.encode(q, "UTF-8")
            return "/search.json?q=$encodedQ&sort=$sort&fields=$SEARCH_FIELDS&limit=$safeSize&page=$safePage"
        }

        val base = endpointPath.replace(Regex("limit=\\d+"), "limit=$safeSize")
        val withLimit = if (base.contains("limit=")) base else {
            if (base.contains("?")) "$base&limit=$safeSize" else "$base?limit=$safeSize"
        }
        return when {
            withLimit.startsWith("/search.json") -> {
                val withFields = if (withLimit.contains("fields=")) withLimit else "$withLimit&fields=$SEARCH_FIELDS"
                "$withFields&page=$safePage"
            }
            withLimit.startsWith("/trending/") -> {
                // Ask for up to 50 unique trending books in one fast call on page 1
                withLimit.replace(Regex("limit=\\d+"), "limit=50")
            }
            else -> "$withLimit&offset=${(safePage - 1) * safeSize}"
        }
    }

    suspend fun fetchList(
        context: Context,
        listDef: DiscoverListDef,
        page: Int = 1,
        freeOnly: Boolean = false,
        yearStart: Int? = null,
        yearEnd: Int? = null,
        forceRefresh: Boolean = false
    ): Result<List<DiscoverBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val safePage = page.coerceAtLeast(1)
            val cacheDir = File(context.cacheDir, "discover_cache").apply { mkdirs() }
            val filterTag = buildString {
                if (freeOnly) append("_free")
                if (yearStart != null) append("_y${yearStart}")
                if (yearEnd != null) append("_t${yearEnd}")
            }
            val cacheFile = File(cacheDir, "${listDef.id}${filterTag}_p$safePage.json")
            if (!forceRefresh && cacheFile.exists()) {
                val age = System.currentTimeMillis() - cacheFile.lastModified()
                if (age in 0..CACHE_TTL_MS) {
                    val cachedItems = runCatching { parseBooksJson(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
                    val filtered = if (freeOnly) cachedItems?.filter { it.isPublicDomain || !it.iaIdentifier.isNullOrBlank() } else cachedItems
                    if (!filtered.isNullOrEmpty()) return@runCatching filtered
                }
            }

            val path = buildPaginatedEndpoint(
                endpointPath = listDef.endpointPath,
                page = safePage,
                pageSize = PAGE_SIZE,
                freeOnly = freeOnly,
                yearStart = yearStart,
                yearEnd = yearEnd
            )
            try {
                val body = httpGet("$API_BASE$path")
                val parsed = parseBooksJson(body)
                val items = if (freeOnly) parsed.filter { it.isPublicDomain || !it.iaIdentifier.isNullOrBlank() } else parsed
                if (items.isNotEmpty()) {
                    runCatching { cacheFile.writeText(body, Charsets.UTF_8) }
                }
                items
            } catch (e: Exception) {
                val stale = cacheFile.takeIf { it.exists() }?.let {
                    runCatching { parseBooksJson(it.readText(Charsets.UTF_8)) }.getOrNull()
                }?.let { list ->
                    if (freeOnly) list.filter { it.isPublicDomain || !it.iaIdentifier.isNullOrBlank() } else list
                }
                if (!stale.isNullOrEmpty()) return@runCatching stale
                throw e
            }
        }
    }

    suspend fun searchBooks(
        query: String,
        page: Int = 1,
        yearStart: Int? = null,
        yearEnd: Int? = null,
        publicDomainOnly: Boolean = false
    ): Result<List<DiscoverBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val qParts = buildList {
                val q = query.trim()
                if (q.isNotBlank()) add(q)
                when {
                    yearStart != null && yearEnd != null -> add("first_publish_year:[$yearStart TO $yearEnd]")
                    yearStart != null -> add("first_publish_year:[$yearStart TO 3000]")
                    yearEnd != null -> add("first_publish_year:[0 TO $yearEnd]")
                }
                if (publicDomainOnly) {
                    add("ebook_access:public")
                    add("has_fulltext:true")
                }
            }
            val rawQuery = qParts.joinToString(" AND ").ifBlank { query.trim() }
            val encoded = URLEncoder.encode(rawQuery, "UTF-8")
            if (encoded.isBlank()) return@runCatching emptyList()
            val safePage = page.coerceAtLeast(1)
            val body = httpGet("$API_BASE/search.json?q=$encoded&fields=$SEARCH_FIELDS&limit=$PAGE_SIZE&page=$safePage")
            val items = parseBooksJson(body)
            if (publicDomainOnly) items.filter { it.isPublicDomain || !it.iaIdentifier.isNullOrBlank() } else items
        }
    }

    /**
     * Fetches directly downloadable public-domain books from Open Library + Internet Archive.
     * Much faster and more reliable than gutendex.com on networks that throttle Gutenberg.
     */
    suspend fun fetchPublicDomainBooks(
        context: Context? = null,
        query: String = "",
        topic: String = "",
        yearStart: Int? = null,
        yearEnd: Int? = null,
        page: Int = 1,
        forceRefresh: Boolean = false
    ): Result<List<DiscoverBookItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val safePage = page.coerceAtLeast(1)
            val qParts = buildList {
                if (query.isNotBlank()) add(query.trim())
                if (topic.isNotBlank()) add("subject:\"${topic.trim()}\"")
                when {
                    yearStart != null && yearEnd != null -> add("first_publish_year:[$yearStart TO $yearEnd]")
                    yearStart != null -> add("first_publish_year:[$yearStart TO 3000]")
                    yearEnd != null -> add("first_publish_year:[0 TO $yearEnd]")
                }
                add("ebook_access:public")
                add("has_fulltext:true")
            }
            val rawQuery = qParts.joinToString(" AND ")
            val encoded = URLEncoder.encode(rawQuery, "UTF-8")
            val cacheKey = "ol_free_${query}_${topic}_${yearStart ?: ""}_${yearEnd ?: ""}_p$safePage"
                .lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]+"), "_").take(72)
            val cacheFile = context?.let {
                File(File(it.cacheDir, "discover_cache").apply { mkdirs() }, "$cacheKey.json")
            }

            if (!forceRefresh && cacheFile != null && cacheFile.exists()) {
                val age = System.currentTimeMillis() - cacheFile.lastModified()
                if (age in 0..CACHE_TTL_MS) {
                    val cached = runCatching { parseBooksJson(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
                    if (!cached.isNullOrEmpty()) return@runCatching cached.filter { !it.iaIdentifier.isNullOrBlank() }
                }
            }

            try {
                val body = httpGet("$API_BASE/search.json?q=$encoded&sort=editions&fields=$SEARCH_FIELDS&limit=$PAGE_SIZE&page=$safePage")
                val items = parseBooksJson(body).filter { !it.iaIdentifier.isNullOrBlank() }
                if (items.isNotEmpty() && cacheFile != null) {
                    runCatching { cacheFile.writeText(body, Charsets.UTF_8) }
                }
                items
            } catch (e: Exception) {
                val stale = cacheFile?.takeIf { it.exists() }?.let {
                    runCatching { parseBooksJson(it.readText(Charsets.UTF_8)) }.getOrNull()
                }?.filter { !it.iaIdentifier.isNullOrBlank() }
                if (!stale.isNullOrEmpty()) return@runCatching stale
                throw e
            }
        }
    }

    suspend fun fetchWorkDescription(workKey: String): String? = withContext(Dispatchers.IO) {
        val cleanKey = workKey.trim().removePrefix("/")
        if (cleanKey.isBlank()) return@withContext null
        runCatching {
            val body = httpGet("$API_BASE/$cleanKey.json")
            extractDescription(body)
        }.getOrNull()
    }

    suspend fun fetchCoverBitmap(coverUrl: String, context: Context? = null): Bitmap? = withContext(Dispatchers.IO) {
        synchronized(coverLock) {
            coverMemoryCache[coverUrl]?.let { return@withContext it }
        }

        val diskFile = context?.let { ctx ->
            val dir = File(ctx.cacheDir, "discover_covers").apply { mkdirs() }
            val key = MessageDigest.getInstance("SHA-256")
                .digest(coverUrl.toByteArray(Charsets.UTF_8))
                .take(12)
                .joinToString("") { "%02x".format(it) }
            File(dir, "$key.img")
        }

        if (diskFile != null && diskFile.exists() && diskFile.length() > 256L) {
            val cachedBmp = runCatching { BitmapFactory.decodeFile(diskFile.absolutePath) }.getOrNull()
            if (cachedBmp != null) {
                synchronized(coverLock) { coverMemoryCache[coverUrl] = cachedBmp }
                return@withContext cachedBmp
            }
        }

        coverSemaphore.withPermit {
            synchronized(coverLock) {
                coverMemoryCache[coverUrl]?.let { return@withPermit it }
            }
            runCatching {
                val bytes = downloadCoverBytesFollowingRedirects(coverUrl) ?: return@runCatching null
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp != null) {
                    synchronized(coverLock) { coverMemoryCache[coverUrl] = bmp }
                    diskFile?.let { runCatching { it.writeBytes(bytes) } }
                }
                bmp
            }.getOrNull()
        }
    }

    private fun downloadCoverBytesFollowingRedirects(startUrl: String): ByteArray? {
        var currentUrl = startUrl.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
        repeat(4) {
            val parsed = URL(currentUrl)
            if (!parsed.protocol.equals("https", ignoreCase = true)) return null
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 10_000
                setRequestProperty("User-Agent", "PustakReader-Android/1.14")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) return null
                currentUrl = URL(parsed, loc).toString()
            } else {
                try {
                    if (code !in 200..299) return null
                    val bytes = conn.inputStream.use { it.readBytes() }
                    return bytes.takeIf { it.size in 256..(3 * 1024 * 1024) }
                } finally {
                    conn.disconnect()
                }
            }
        }
        return null
    }

    private fun httpGet(urlStr: String): String {
        var lastError: Exception? = null
        val timeouts = listOf(10_000 to 12_000, 12_000 to 18_000)
        for ((connectMs, readMs) in timeouts) {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                requestMethod = "GET"
                connectTimeout = connectMs
                readTimeout = readMs
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "PustakReader-Android/1.16")
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Catalog request failed (HTTP $code)")
                }
                return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (e: java.net.SocketTimeoutException) {
                lastError = e
            } finally {
                conn.disconnect()
            }
        }
        throw lastError ?: IllegalStateException("Catalog request timed out")
    }

    /**
     * Parses Open Library JSON responses for trending, subjects,
     * and search endpoints into a unified [DiscoverBookItem] list.
     */
    internal fun parseBooksJson(jsonText: String): List<DiscoverBookItem> {
        val root = JSONObject(jsonText)
        val arr = root.optJSONArray("works") ?: root.optJSONArray("docs") ?: return emptyList()
        val seen = HashSet<String>()

        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isBlank()) continue

                val key = obj.optString("key", "").trim()
                val dedupeKey = if (key.isNotBlank()) key else title.lowercase(Locale.ROOT)
                if (!seen.add(dedupeKey)) continue

                val author = when {
                    obj.optJSONArray("author_name")?.length() ?: 0 > 0 -> {
                        obj.getJSONArray("author_name").optString(0, "").trim()
                    }
                    obj.optJSONArray("authors")?.length() ?: 0 > 0 -> {
                        obj.getJSONArray("authors").optJSONObject(0)?.optString("name", "")?.trim().orEmpty()
                    }
                    else -> ""
                }.ifBlank { "Unknown Author" }

                val coverId = when {
                    obj.has("cover_i") && !obj.isNull("cover_i") -> obj.optInt("cover_i", 0)
                    obj.has("cover_id") && !obj.isNull("cover_id") -> obj.optInt("cover_id", 0)
                    else -> 0
                }.takeIf { it > 0 }

                val year = obj.optInt("first_publish_year", 0).takeIf { it > 0 }
                val editions = obj.optInt("edition_count", 0).coerceAtLeast(0)
                val rating = if (obj.has("ratings_average") && !obj.isNull("ratings_average")) {
                    obj.optDouble("ratings_average", 0.0).toFloat().takeIf { it > 0f }
                } else null

                val iaId = obj.optJSONArray("ia")?.let { iaArr ->
                    if (iaArr.length() > 0) iaArr.optString(0, "").trim().takeIf { it.isNotBlank() } else null
                }
                val publicScan = obj.optBoolean("public_scan_b", false) ||
                    obj.optString("ebook_access", "").equals("public", ignoreCase = true)

                add(
                    DiscoverBookItem(
                        workKey = key,
                        title = title,
                        author = author,
                        firstPublishYear = year,
                        coverId = coverId,
                        editionCount = editions,
                        ratingAverage = rating,
                        iaIdentifier = iaId,
                        isPublicDomain = publicScan
                    )
                )
            }
        }
    }

    /**
     * Resolves verified free public-domain download options for a Discover book:
     * 1) Internet Archive direct EPUB/PDF first (fast & reliable when `ia` + `public_scan_b` are set)
     * 2) Project Gutenberg EPUB fallback when Archive.org has no direct files
     */
    suspend fun resolveDownloadSources(book: DiscoverBookItem): List<DownloadSourceOption> = withContext(Dispatchers.IO) {
        val options = mutableListOf<DownloadSourceOption>()

        // 1. Check Internet Archive metadata FIRST (fast, avoids Gutenberg timeouts)
        val iaId = book.iaIdentifier?.trim().orEmpty()
        if (iaId.isNotBlank() && book.isPublicDomain) {
            runCatching {
                val metaJson = httpGet("https://archive.org/metadata/$iaId")
                options.addAll(parseArchiveDownloadOptions(iaId, book.title, book.author, metaJson))
            }
        }

        // 2. Fallback to Project Gutenberg (OPDS / Gutendex) only if Archive.org didn't yield options
        if (options.isEmpty()) {
            val gutenbergMatches = GutenbergRepository.searchClassics(query = book.title).getOrDefault(emptyList())
            val normTitle = book.title.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
            val matchingGutenberg = gutenbergMatches.filter { item ->
                val gTitle = item.title.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
                gTitle == normTitle || gTitle.contains(normTitle) || normTitle.contains(gTitle)
            }.take(2)

            matchingGutenberg.forEach { item ->
                options.add(
                    DownloadSourceOption(
                        id = "gutenberg_${item.id}",
                        title = item.title,
                        author = item.author,
                        sourceLabel = "Project Gutenberg",
                        formatLabel = "EPUB",
                        downloadUrl = item.epubUrl
                    )
                )
            }
        }

        options
    }

    internal fun parseArchiveDownloadOptions(
        iaId: String,
        title: String,
        author: String,
        metadataJson: String
    ): List<DownloadSourceOption> {
        val root = JSONObject(metadataJson)
        val files = root.optJSONArray("files") ?: return emptyList()
        var epubName: String? = null
        var pdfName: String? = null

        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name", "").trim()
            if (name.isBlank()) continue
            val lower = name.lowercase(Locale.ROOT)
            val isPrivate = f.optString("private", "false").equals("true", ignoreCase = true)
            if (isPrivate) continue
            if (epubName == null && lower.endsWith(".epub")) epubName = name
            if (pdfName == null && lower.endsWith(".pdf") && !lower.contains("_encrypted")) pdfName = name
        }

        return buildList {
            if (epubName != null) {
                val encoded = URLEncoder.encode(epubName, "UTF-8").replace("+", "%20")
                add(
                    DownloadSourceOption(
                        id = "ia_epub_$iaId",
                        title = title,
                        author = author,
                        sourceLabel = "Internet Archive",
                        formatLabel = "EPUB",
                        downloadUrl = "https://archive.org/download/$iaId/$encoded"
                    )
                )
            }
            if (pdfName != null) {
                val encoded = URLEncoder.encode(pdfName, "UTF-8").replace("+", "%20")
                add(
                    DownloadSourceOption(
                        id = "ia_pdf_$iaId",
                        title = title,
                        author = author,
                        sourceLabel = "Internet Archive",
                        formatLabel = "PDF",
                        downloadUrl = "https://archive.org/download/$iaId/$encoded"
                    )
                )
            }
        }
    }

    internal fun extractDescription(workJson: String): String? {
        val root = JSONObject(workJson)
        val raw = when {
            !root.has("description") || root.isNull("description") -> return null
            root.optJSONObject("description") != null -> root.getJSONObject("description").optString("value", "")
            else -> root.optString("description", "")
        }
        return raw
            .replace(Regex("\\s+"), " ")
            .trim()
            .takeIf { it.isNotBlank() }
    }
}
