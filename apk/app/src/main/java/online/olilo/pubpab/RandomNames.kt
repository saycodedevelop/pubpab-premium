package online.olilo.pubpab

import java.util.Locale
import kotlin.random.Random

/**
 * ชื่อสุ่มตอนเปิดครั้งแรก เช่น "มะม่วงสีฟ้า" — ชุดคำเดียวกับ randomName ในเว็บ (client/src/locales/<ภาษา>.ts)
 * เลือกภาษาตามภาษาของแอป (ภาษาที่ไม่มีใช้อังกฤษ เหมือน values/strings.xml)
 */
object RandomNames {

    /** คำนาม x สี แล้วประกอบตามลำดับคำ/เพศของคำในภาษานั้น */
    class Words internal constructor(
        val things: List<String>,
        val colors: List<String>,
        private val compose: (thing: Int, color: Int) -> String,
    ) {
        fun random(random: Random): String = compose(random.nextInt(things.size), random.nextInt(colors.size))

        /** ทุกชื่อที่สุ่มได้ (ให้เทสเช็กความยาว) */
        fun all(): List<String> = things.indices.flatMap { t -> colors.indices.map { c -> compose(t, c) } }
    }

    private fun words(things: List<String>, colors: List<String>, join: (thing: String, color: String) -> String) =
        Words(things, colors) { t, c -> join(things[t], colors[c]) }

    /** ภาษาที่สีต้องเข้ากับเพศของคำนาม: things = (คำ, 'm'/'f'/'n'), colors = (ชาย, หญิง) */
    private fun gendered(
        things: List<Pair<String, Char>>,
        colors: List<Pair<String, String>>,
        join: (thing: String, color: String) -> String,
    ) = Words(things.map { it.first }, colors.map { it.first }) { t, c ->
        val (thing, gender) = things[t]
        join(thing, if (gender == 'm') colors[c].first else colors[c].second)
    }

    private val th = words(
        listOf(
            "ส้มโอ", "มะม่วง", "แตงโม", "ทุเรียน", "มังคุด", "เงาะ", "ลำไย", "กล้วย",
            "แมว", "ช้าง", "นกฮูก", "เต่า", "กระต่าย", "แพนด้า", "ปลาทอง", "ไดโนเสาร์",
        ),
        listOf("สีฟ้า", "สีชมพู", "สีทอง", "สีเขียว", "สีส้ม", "สีม่วง", "สีแดง", "สีเงิน", "สีขาว", "สีครีม"),
    ) { thing, color -> thing + color }

    private val en = words(
        listOf(
            "Pomelo", "Mango", "Melon", "Durian", "Mangosteen", "Rambutan", "Longan", "Banana",
            "Cat", "Elephant", "Owl", "Turtle", "Rabbit", "Panda", "Goldfish", "Dinosaur",
        ),
        listOf("Blue", "Pink", "Golden", "Green", "Orange", "Purple", "Red", "Silver", "White", "Cream"),
    ) { thing, color -> "$color $thing" }

    private val zhCN = words(
        listOf("柚子", "芒果", "西瓜", "榴莲", "山竹", "红毛丹", "龙眼", "香蕉", "猫咪", "大象", "猫头鹰", "乌龟", "兔子", "熊猫", "金鱼", "恐龙"),
        listOf("蓝色", "粉色", "金色", "绿色", "橙色", "紫色", "红色", "银色", "白色", "奶油色"),
    ) { thing, color -> color + thing }

    private val zhTW = words(
        listOf("柚子", "芒果", "西瓜", "榴槤", "山竹", "紅毛丹", "龍眼", "香蕉", "貓咪", "大象", "貓頭鷹", "烏龜", "兔子", "熊貓", "金魚", "恐龍"),
        listOf("藍色", "粉紅", "金色", "綠色", "橘色", "紫色", "紅色", "銀色", "白色", "奶油色"),
    ) { thing, color -> color + thing }

    private val ja = words(
        listOf(
            "ザボン", "マンゴー", "スイカ", "ドリアン", "マンゴスチン", "ランブータン", "リュウガン", "バナナ",
            "ネコ", "ゾウ", "フクロウ", "カメ", "ウサギ", "パンダ", "キンギョ", "恐竜",
        ),
        listOf("青い", "ピンクの", "金色の", "緑の", "オレンジの", "紫の", "赤い", "銀色の", "白い", "クリーム色の"),
    ) { thing, color -> color + thing }

    private val ko = words(
        listOf(
            "자몽", "망고", "수박", "두리안", "망고스틴", "람부탄", "용안", "바나나",
            "고양이", "코끼리", "부엉이", "거북이", "토끼", "판다", "금붕어", "공룡",
        ),
        listOf("파란", "분홍", "황금", "초록", "주황", "보라", "빨간", "은빛", "하얀", "크림색"),
    ) { thing, color -> "$color $thing" }

    private val vi = words(
        listOf(
            "Bưởi", "Xoài", "Dưa Hấu", "Sầu Riêng", "Măng Cụt", "Chôm Chôm", "Nhãn", "Chuối",
            "Mèo", "Voi", "Cú", "Rùa", "Thỏ", "Gấu Trúc", "Cá Vàng", "Khủng Long",
        ),
        listOf("Xanh", "Hồng", "Vàng Kim", "Xanh Lá", "Cam", "Tím", "Đỏ", "Bạc", "Trắng", "Màu Kem"),
    ) { thing, color -> "$thing $color" }

    private val id = words(
        listOf(
            "Jeruk Bali", "Mangga", "Semangka", "Durian", "Manggis", "Rambutan", "Kelengkeng", "Pisang",
            "Kucing", "Gajah", "Burung Hantu", "Kura-kura", "Kelinci", "Panda", "Ikan Mas", "Dinosaurus",
        ),
        listOf("Biru", "Merah Muda", "Emas", "Hijau", "Oranye", "Ungu", "Merah", "Perak", "Putih", "Krem"),
    ) { thing, color -> "$thing $color" }

    private val es = words(
        listOf(
            "Pomelo", "Mango", "Melón", "Durián", "Mangostán", "Rambután", "Longan", "Plátano",
            "Gato", "Elefante", "Búho", "Tortuga", "Conejo", "Panda", "Pulpo", "Dinosaurio",
        ),
        listOf("Azul", "Rosa", "Verde", "Naranja", "Violeta", "Turquesa", "Lila", "Coral", "Celeste", "Fucsia"),
    ) { thing, color -> "$thing $color" }

    private val fr = words(
        listOf(
            "Pomelo", "Mangue", "Pastèque", "Durian", "Mangoustan", "Ramboutan", "Longane", "Banane",
            "Chat", "Éléphant", "Hibou", "Tortue", "Lapin", "Panda", "Poisson", "Dinosaure",
        ),
        listOf("Rose", "Orange", "Turquoise", "Crème", "Corail", "Lilas", "Indigo", "Émeraude", "Saphir", "Marine"),
    ) { thing, color -> "$thing $color" }

    private val pt = words(
        listOf(
            "Pomelo", "Manga", "Melancia", "Durião", "Mangostão", "Rambutã", "Longana", "Banana",
            "Gato", "Elefante", "Coruja", "Tartaruga", "Coelho", "Panda", "Polvo", "Dinossauro",
        ),
        listOf("Azul", "Rosa", "Verde", "Laranja", "Lilás", "Turquesa", "Creme", "Coral", "Vinho", "Prata"),
    ) { thing, color -> "$thing $color" }

    /** คุณศัพท์ไม่มีคำนำหน้า: der → -er, die → -e, das → -es (rosa, lila, orange ไม่ผัน) */
    private val de = run {
        val things = listOf(
            "Pampelmuse" to 'f', "Mango" to 'f', "Melone" to 'f', "Durian" to 'f', "Banane" to 'f', "Litschi" to 'f',
            "Katze" to 'f', "Eule" to 'f', "Schildkröte" to 'f', "Ananas" to 'f',
            "Elefant" to 'm', "Hase" to 'm', "Panda" to 'm', "Goldfisch" to 'm', "Dinosaurier" to 'm', "Pinguin" to 'm',
        )
        val colors = listOf("blau", "rosa", "golden", "grün", "orange", "lila", "rot", "silbern", "weiß", "türkis")
        val invariant = setOf("rosa", "lila", "orange")
        Words(things.map { it.first }, colors) { t, c ->
            val (thing, gender) = things[t]
            val color = colors[c]
            val adjective = if (color in invariant) color else color + when (gender) {
                'm' -> "er"
                'f' -> "e"
                else -> "es"
            }
            "${adjective.replaceFirstChar { it.uppercaseChar() }} $thing"
        }
    }

    /** прилагательное согласуется с родом */
    private val ru = gendered(
        listOf(
            "Ананас" to 'm', "Лимон" to 'm', "Арбуз" to 'm', "Дуриан" to 'm', "Мангостин" to 'm', "Банан" to 'm',
            "Кот" to 'm', "Слон" to 'm', "Филин" to 'm', "Кролик" to 'm', "Панда" to 'f', "Черепаха" to 'f',
            "Сова" to 'f', "Рыбка" to 'f', "Лиса" to 'f', "Динозавр" to 'm',
        ),
        listOf(
            "Синий" to "Синяя", "Розовый" to "Розовая", "Золотой" to "Золотая", "Зелёный" to "Зелёная", "Оранжевый" to "Оранжевая",
            "Фиолетовый" to "Фиолетовая", "Красный" to "Красная", "Серебряный" to "Серебряная", "Белый" to "Белая", "Голубой" to "Голубая",
        ),
    ) { thing, color -> "$color $thing" }

    private val hi = words(
        listOf(
            "आम", "तरबूज़", "केला", "अनार", "पपीता", "नारियल",
            "बिल्ली", "हाथी", "उल्लू", "कछुआ", "खरगोश", "पांडा", "मछली", "डायनासोर", "मोर", "तोता",
        ),
        listOf("गुलाबी", "नारंगी", "बैंगनी", "आसमानी", "जामुनी", "फ़िरोज़ी", "सिंदूरी", "बादामी", "धानी", "सुनहरी"),
    ) { thing, color -> "$color $thing" }

    /** الصفة تتبع الموصوف في التذكير والتأنيث */
    private val ar = gendered(
        listOf(
            "المانجو" to 'm', "البطيخ" to 'm', "الموز" to 'm', "الرمان" to 'm', "الليمون" to 'm', "الأناناس" to 'm',
            "القط" to 'm', "الفيل" to 'm', "البوم" to 'm', "الأرنب" to 'm', "الباندا" to 'm', "الديناصور" to 'm',
            "السلحفاة" to 'f', "السمكة" to 'f', "الزرافة" to 'f', "الفراشة" to 'f',
        ),
        listOf(
            "الأزرق" to "الزرقاء", "الوردي" to "الوردية", "الذهبي" to "الذهبية", "الأخضر" to "الخضراء", "البرتقالي" to "البرتقالية",
            "البنفسجي" to "البنفسجية", "الأحمر" to "الحمراء", "الفضي" to "الفضية", "الأبيض" to "البيضاء", "الكريمي" to "الكريمية",
        ),
    ) { thing, color -> "$thing $color" }

    /** key = ภาษาเดียวกับ values-xx ของแอป */
    val LANGUAGES: Map<String, Words> = mapOf(
        "en" to en, "th" to th, "zh-CN" to zhCN, "zh-TW" to zhTW, "ja" to ja, "ko" to ko, "vi" to vi, "id" to id,
        "es" to es, "fr" to fr, "de" to de, "pt" to pt, "ru" to ru, "hi" to hi, "ar" to ar,
    )

    /** ภาษาของแอป → key ใน [LANGUAGES] (จีนตัวเต็ม = มี script Hant หรือเป็นไต้หวัน/ฮ่องกง/มาเก๊า) */
    fun languageOf(locale: Locale): String = when (val lang = locale.language) {
        "zh" -> if (locale.script == "Hant" || (locale.script.isEmpty() && locale.country in TRADITIONAL)) "zh-TW" else "zh-CN"
        "in", "id" -> "id"
        else -> if (lang in LANGUAGES) lang else "en"
    }

    fun random(locale: Locale, random: Random = Random.Default): String = LANGUAGES.getValue(languageOf(locale)).random(random)

    private val TRADITIONAL = setOf("TW", "HK", "MO")
}
