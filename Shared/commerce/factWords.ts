/**
 * The words that say a filter's answer in a product's name.
 *
 * Each answer's own words count already, in both languages, and an answer
 * named "Drawers and cabinet" is said by either half; these are the others
 * sellers use for the same thing — "powerbank", "ladies", "1080p", "كفر".
 * By field key, then by the answer's English value. Read by `productFacts.ts`
 * and by nothing a shopper's browser downloads.
 *
 * A word that could mean something else is left out rather than guessed:
 * "volume" in a shampoo's name is a promise, in a mascara's a kind, and a
 * wrong fact puts a product under a filter that says something false of it.
 */

/**
 * Keys whose answers' own words prove nothing in a name: "dry" is a shampoo,
 * a skin or a wine, so only the phrases below are read for these.
 */
export const ONLY_PHRASES: ReadonlySet<string> = new Set([
  "skintype", "concern", "hairtype", "hairconcern", "freefrom", "coverage", "concentration", "light", "heel", "sleeve",
  "garmentlength", "neckline", "level", "goal", "suits", "wear", "measures", "batterydays", "panel", "edition", "place",
  "fit", "bagsize", "babyskin", "userlevel", "controls", "teaches", "assembly", "lifestage",
]);

/**
 * Answers that win over any other in a name, for a filter that takes one: a
 * "powder brush" is a brush and a "lipstick case" no lipstick.
 */
export const COMES_FIRST: Readonly<Record<string, readonly string[]>> = {
  makeuptype: ["Brush", "Sponge", "Makeup remover"],
};

/** Fields a description's opening says nothing of: its metres are a sensor's range, not a cable's length. */
export const NAME_ONLY: ReadonlySet<string> = new Set(["length", "width", "height", "drop"]);

export const FACT_WORDS: Record<string, Record<string, readonly string[]>> = {
  /* ------------------------------------------------------- electronics --- */
  os: {
    iOS: ["iphone", "ايفون"],
    Android: ["galaxy", "samsung", "xiaomi", "redmi", "poco", "oppo", "honor", "oneplus", "realme", "infinix", "tecno", "vivo", "nothing phone", "google pixel", "سامسونج", "جالكسي", "شاومي", "هونر"],
    iPadOS: ["ipad", "ايباد"],
    Windows: ["windows", "win 11", "win11", "win 10", "surface pro"],
    macOS: ["macbook", "imac", "mac mini", "mac studio", "ماك بوك"],
    ChromeOS: ["chromebook", "chrome os"],
    "No system": ["freedos", "free dos", "no os", "without windows"],
    Tizen: ["samsung"],
    webOS: ["web os", "lg"],
    "Google TV": ["google tv"],
    "Android TV": ["android tv"],
    "Fire TV": ["fire tv", "fire stick"],
  },
  processor: {
    /* Never a bare "A17": it is a Samsung Galaxy as often as it is Apple's chip. */
    Apple: ["bionic", "iphone", "ipad"],
    Snapdragon: ["snapdragon"],
    MediaTek: ["mediatek", "dimensity", "helio"],
    "Google Tensor": ["tensor", "google pixel"],
    "Intel Core i3": ["i3"], "Intel Core i5": ["i5"], "Intel Core i7": ["i7"], "Intel Core i9": ["i9"],
    "Intel Core Ultra": ["core ultra", "ultra 5", "ultra 7", "ultra 9"],
    "AMD Ryzen 5": ["ryzen 5", "ryzen ai 5"], "AMD Ryzen 7": ["ryzen 7", "ryzen ai 7"], "AMD Ryzen 9": ["ryzen 9", "ryzen ai 9"],
    "Apple M series": ["m1", "m2", "m3", "m4", "m5", "macbook", "imac"],
  },
  network: { "5G": ["5g"], "4G": ["4g", "lte"] },
  sim: { "Dual SIM": ["dual sim", "2 sim", "شريحتين"], eSIM: ["esim", "e sim"], "Single SIM": ["single sim"] },
  waterresistant: { Yes: ["water resistant", "waterproof", "water proof", "ip65", "ip66", "ip67", "ip68", "ipx4", "ipx5", "ipx7", "5atm", "5 atm", "مقاوم للماء", "ضد الماء"] },
  cellular: { "Wi-Fi + Cellular": ["cellular", "5g", "4g", "lte", "sim"], "Wi-Fi only": ["wifi only", "wi fi only", "wifi", "wi fi"] },
  stylus: { Yes: ["stylus", "s pen", "with pen", "apple pencil", "قلم"] },
  computertype: {
    "Gaming laptop": ["gaming notebook", "لابتوب قيمنق", "لاب توب العاب"],
    Laptop: ["notebook", "macbook", "chromebook", "ultrabook", "لاب توب", "ماك بوك"],
    "2-in-1": ["2 in 1", "convertible"],
    "All-in-one": ["all in one", "imac", "aio"],
    Desktop: ["mini pc", "desktop pc", "tower", "mac mini", "كمبيوتر"],
    Monitor: ["شاشة كمبيوتر"],
    Keyboard: ["كيبورد"],
  },
  graphics: { "NVIDIA GeForce RTX": ["rtx"], "NVIDIA GeForce GTX": ["gtx"], "AMD Radeon": ["radeon"], Integrated: ["iris", "integrated graphics", "uhd graphics"] },
  touchscreen: { Yes: ["touchscreen", "touch screen", "touch display", "شاشة لمس"] },
  resolution: {
    "8K": ["8k"],
    "4K": ["4k", "uhd", "ultra hd", "2160p"],
    "2K": ["2k", "qhd", "wqhd", "1440p"],
    "Full HD": ["fhd", "fullhd", "1080p"],
    HD: ["720p"],
  },
  audiotype: {
    Earbuds: ["earbud", "ear bud", "earphone", "in ear", "airpods", "buds", "tws", "ايربودز", "سماعات اذن"],
    "Over-ear headphones": ["headphone", "over ear", "on ear", "سماعة راس", "سماعات راس"],
    Neckband: ["neck band"],
    Soundbar: ["sound bar", "ساوندبار"],
    Microphone: ["mic", "مايك"],
    "Portable speaker": ["bluetooth speaker", "wireless speaker", "party speaker", "سبيكر", "سماعة بلوتوث"],
    Speaker: ["subwoofer", "home theatre", "home theater"],
    Headset: ["headset"],
  },
  connection: { Wireless: ["bluetooth", "cordless", "بلوتوث"], Wired: ["wired", "3.5mm"] },
  anc: { Yes: ["anc", "noise cancelling", "noise canceling", "noise cancellation", "عزل الضوضاء", "الغاء الضوضاء"] },
  mic: { Yes: ["mic", "microphone", "ميكروفون", "مايك"] },
  wearabletype: {
    "Kids' watch": ["kids watch", "kids smartwatch", "ساعة اطفال"],
    Smartwatch: ["smart watch", "apple watch", "galaxy watch", "ساعه ذكيه"],
    "Fitness band": ["fitness tracker", "smart band", "سوار ذكي"],
    Strap: ["watch strap", "watch band", "strap"],
  },
  gps: { Yes: ["gps"] },
  heartrate: { Yes: ["heart rate", "نبض القلب"] },
  calls: { Yes: ["bluetooth calling", "bluetooth call", "calling", "مكالمات"] },
  strap: { Metal: ["steel strap", "milanese", "metal"], Silicone: ["sport band", "rubber strap"] },
  tvtype: {
    TV: ["tv", "television", "تلفاز"],
    "Streaming device": ["streaming", "tv box", "tv stick", "fire stick", "chromecast", "apple tv", "رسيفر"],
    "TV mount": ["tv mount", "tv bracket", "wall mount"],
  },
  panel: { OLED: ["oled", "qd oled"], QLED: ["qled", "neo qled"], "Mini LED": ["mini led", "miniled"], LED: ["led", "lcd", "nanocell", "uled"] },
  smarttv: { Yes: ["smart tv", "google tv", "android tv", "webos", "tizen", "smart", "تلفزيون ذكي", "سمارت"] },
  hdr: { Yes: ["hdr", "hdr10", "dolby vision"] },
  cameratype: {
    Action: ["action camera", "action cam", "gopro", "osmo action"],
    Instant: ["instant camera", "instax", "polaroid"],
    Compact: ["digital camera", "powershot", "point and shoot"],
    Doorbell: ["video doorbell", "door bell"],
    Recorder: ["nvr", "dvr", "xvr", "video recorder"],
    Security: ["security camera", "cctv", "ip camera", "network camera", "surveillance", "bullet", "dome", "turret", "ptz", "bulletcam", "domecam", "turretcam", "indoorcam", "كاميرا مراقبة"],
    "Mount and tripod": ["mount", "mounting", "tripod", "gimbal", "bracket", "junction box", "junctionbox", "ترايبود"],
    Drone: ["درون"],
  },
  camerashape: {
    Dome: ["domecam"], Bullet: ["bulletcam"], Turret: ["turretcam", "eyeball"],
    "Pan and tilt": ["pan tilt", "ptz", "360"], "Indoor cube": ["cube", "indoorcam"],
  },
  cameralink: { "Wi-Fi": ["wifi", "wi fi", "wireless"], "4G SIM": ["4g", "lte"], Wired: ["coaxial", "hdcvi", "analog", "analogue"] },
  nightvision: { Yes: ["night vision", "infrared", "ir", "colorvu", "full color", "رؤية ليلية"] },
  place: {
    Indoor: ["indoor", "داخلي", "indoorcam"], Outdoor: ["outdoor", "خارجي"],
    Interior: ["interior", "dashboard", "seat"], Exterior: ["exterior"], Boot: ["boot", "trunk"], Engine: ["engine"], Wheels: ["wheel", "tyre", "tire"],
  },
  gamingtype: {
    Controller: ["dualsense", "dualshock", "joystick", "gamepad", "joy con", "يد بلايستيشن"],
    "Gaming headset": ["headset"],
    "Gift card": ["voucher", "psn card", "gift code", "بطاقة شحن"],
    Console: ["playstation 5", "ps5 slim", "ps5 pro", "xbox series", "nintendo switch", "steam deck"],
    Game: ["video game"],
  },
  platform: {
    PlayStation: ["ps5", "ps4", "dualsense", "dualshock", "بلاي ستيشن"], Xbox: ["xbox"], "Nintendo Switch": ["nintendo", "switch 2"], PC: ["pc", "steam"],
  },
  edition: { Disc: ["disc", "disk", "blu ray"], Digital: ["digital"], Slim: ["slim"], Pro: ["pro"] },
  accessorytype: {
    "Power bank": ["powerbank", "portable charger", "باوربانك", "خازن"],
    "Screen protector": ["tempered glass", "screen guard", "privacy glass", "لاصق شاشة", "حماية شاشة"],
    Charger: ["charging", "wall adapter", "car charger", "شواحن"],
    "Case and cover": ["phone case", "كفر", "جراب"],
    "Memory and storage": ["memory card", "micro sd", "microsd", "sd card", "ssd", "flash drive", "usb drive", "hard drive", "hdd", "فلاش", "هارد"],
    "Holder and stand": ["mount", "tripod", "holder", "حامل جوال"],
    "Hub and adapter": ["usb hub", "dock", "docking", "converter", "dongle", "switch", "router"],
    "Smart home": ["smart plug", "smart bulb", "smart lock", "detector", "motion sensor", "alarm", "siren", "security hub", "keypad"],
    Cable: ["cord", "network cable", "كابل", "سلك", "وصلة"],
    /* style's own */
    Necklace: ["pendant", "choker", "سلسال", "عقد"], Bracelet: ["bangle", "اسوارة"], Earrings: ["earring", "studs", "اقراط", "حلقان"],
    "Jewellery set": ["jewelry set", "jewellery set"], Watch: ["wristwatch"], Sunglasses: ["sun glasses"], "Scarf and shawl": ["hijab", "shayla", "حجاب", "شيلة"],
    "Hat and cap": ["beanie", "كاب"], "Prayer beads": ["misbaha", "tasbih", "سبحة"],
  },
  compatible: { iPhone: ["magsafe", "ايفون"], Samsung: ["galaxy"], "Apple Watch": ["iwatch"], Universal: ["universal"] },
  connector: {
    "USB-C": ["usb c", "type c", "usbc", "typec", "تايب سي"], Lightning: ["لايتنينج"], "Micro-USB": ["micro usb"], "USB-A": ["usb a"],
    Wireless: ["wireless", "magsafe", "qi", "qi2"],
  },

  /* ---------------------------------------------------- home & kitchen --- */
  appliancetype: {
    "Air fryer": ["airfryer", "ايرفراير", "اير فراير"],
    "Coffee machine": ["coffee maker", "espresso", "nespresso", "صانعة قهوة"],
    "Stand mixer": ["kitchen machine", "dough mixer", "عجان"],
    "Hand blender": ["stick blender", "immersion blender"],
    Mixer: ["hand mixer"], Juicer: ["citrus press"], Kettle: ["غلاية ماء"], Toaster: ["sandwich maker"], Grill: ["bbq", "شوايه"], Hob: ["cooktop", "gas cooker", "stove"],
  },
  dishwasher: { Yes: ["dishwasher safe"] },
  cord: { Cordless: ["cordless", "wireless", "battery powered"], Corded: ["corded"] },
  controls: { Touch: ["touch", "touch control", "touch panel"], Dial: ["dial", "knob"] },
  cookwaretype: {
    "Pressure cooker": ["قدر ضغط"], Pan: ["frying pan", "frypan", "wok", "skillet", "مقلاية"], Pot: ["casserole", "saucepan", "stockpot", "طنجرة"],
    Bakeware: ["baking tray", "baking pan", "cake tin", "صينية"], "Dinner set": ["dinnerware", "crockery"], "Tea and coffee set": ["tea set", "coffee set", "teapot", "ابريق"],
    Cutlery: ["spoon", "fork"], "Cup and mug": ["tumbler", "كوب"], "Plate and bowl": ["صحن"], Flask: ["thermos", "vacuum flask", "dallah", "ترمس", "دلة"],
    "Food container": ["lunch box", "storage container", "food storage", "jar"], "Kitchen tools": ["utensil", "spatula", "peeler", "chopping board"],
  },
  hob: { Induction: ["induction"], Gas: ["gas"], Electric: ["electric hob"] },
  ovensafe: { Yes: ["oven safe"] },
  furnituretype: {
    "TV unit": ["tv stand", "tv table", "tv cabinet"], Sofa: ["couch", "sectional", "صوفا", "قنفة"], Bed: ["bed frame", "headboard"], Chair: ["armchair", "recliner", "كراسي"],
    "Coffee table": ["side table", "طاولة جانبية"], Wardrobe: ["closet", "كبت"], "Drawers and cabinet": ["dresser", "nightstand", "bedside table", "كوميدينة", "خزانة"],
    "Shelf and bookcase": ["bookshelf", "shelving", "رف"], "Stool and pouf": ["ottoman", "bench", "بوف"],
  },
  bedsize: { Single: ["single", "90x190", "120x200"], Double: ["160x200"], King: ["king size", "180x200"], Queen: ["queen size"], "Super king": ["200x200"] },
  room: { "Living room": ["living room", "صالة"], Outdoor: ["garden", "patio", "outdoor"], Bathroom: ["bath", "حمام"] },
  withstorage: { Yes: ["with storage", "storage bed", "مع تخزين"] },
  assembly: { "Needs assembly": ["flat pack", "self assembly"], Assembled: ["fully assembled"] },
  decortype: {
    "Ceiling light": ["chandelier", "pendant light", "ceiling lamp", "ثريا"], "Floor lamp": ["standing lamp"], "Table lamp": ["desk lamp", "bedside lamp", "اباجورة"], "Wall light": ["wall lamp", "sconce"],
    "String light": ["led strip", "fairy light"], Rug: ["carpet", "سجاد", "زولية"], Curtain: ["blind", "ستاير"], Candle: ["شموع"], Clock: ["wall clock"], "Frame and wall art": ["wall art", "photo frame", "painting", "poster", "برواز", "لوحة"],
    "Plant and planter": ["artificial plant", "plant pot"], "Incense burner": ["mabkhara", "oud burner"], Lamp: ["lampshade"],
  },
  light: { "Warm white": ["warm white", "warm light", "2700k", "3000k"], "Cool white": ["cool white", "4000k"], Daylight: ["daylight", "6500k", "6000k"], Colour: ["rgb", "colour changing", "color changing"] },
  lamppower: { Mains: ["plug in"], Battery: ["battery"], Solar: ["solar"] },
  beddingtype: { "Bed sheet": ["fitted sheet", "sheet set", "bedsheet", "شراشف"], Duvet: ["comforter", "quilt"], Pillow: ["cushion", "وسادة"], Towel: ["منشفه", "فوطة", "مناشف"], Blanket: ["throw"], Bathrobe: ["bath robe"] },
  hometype: {
    "Robot vacuum": ["robot cleaner", "robotic vacuum"], "Vacuum cleaner": ["vacuum", "hoover"], "Garment steamer": ["steamer"], Iron: ["steam iron"], "Washer dryer": ["washer and dryer"], "Washing machine": ["washer", "front load", "top load"],
    Fridge: ["refrigerator", "براد"], "Water dispenser": ["water cooler"], "Air conditioner": ["split ac", "portable ac"], Heater: ["radiator", "مدفأة"], Dryer: ["tumble dryer"],
  },
  inverter: { Yes: ["inverter", "انفرتر"] },
  smart: { Yes: ["smart", "wifi", "wi fi", "app control", "ذكي", "ذكية"] },
  cleaningtype: {
    "Laundry detergent": ["detergent", "washing powder", "مسحوق غسيل"], "Fabric softener": ["softener", "comfort"], Dishwashing: ["dish soap", "dishwasher tablet", "dish wash", "سائل جلي"], Cleaner: ["disinfectant", "bleach", "cleaning spray", "ديتول"],
    Bin: ["trash can", "dustbin", "garbage bin"], "Storage box": ["storage bin", "container"], Organiser: ["organizer", "rack", "shelf"], "Cloth and sponge": ["wipe", "microfibre cloth", "microfiber cloth"], "Mop and bucket": ["spin mop"], "Laundry basket": ["laundry hamper"],
  },
  cleanerform: { Pods: ["capsule", "tablet"], Wipes: ["wipe"] },

  /* ------------------------------------------------------------ beauty --- */
  skinproduct: {
    Sunscreen: ["sunblock", "sun cream", "sun screen", "spf", "صن بلوك"], Cleanser: ["face wash", "cleansing", "micellar", "facial wash", "makeup remover"], Toner: ["face mist"], Serum: ["ampoule", "essence", "سيرم"],
    "Eye care": ["eye cream", "eye gel", "eye patch", "eye serum", "under eye"], "Lip care": ["lip balm", "lip mask", "lip oil", "lip scrub"], "Face mask": ["mask", "sheet mask", "clay mask", "ماسك"], Scrub: ["exfoliator", "exfoliating", "peeling"],
    Moisturiser: ["moisturizer", "moisturising", "moisturizing", "hydrating", "lotion"], "Face oil": ["facial oil", "oil"], "Skincare set": ["kit", "gift set", "skin set"], "Skincare tools": ["roller", "gua sha", "blackhead remover", "sleep mask", "facial brush", "cleansing brush"],
  },
  skintype: { Dry: ["dry skin", "بشرة جافة"], Oily: ["oily skin", "بشرة دهنية"], Combination: ["combination skin"], Normal: ["normal skin"], Sensitive: ["sensitive skin", "sensitive", "بشرة حساسة"], "All skin types": ["all skin type"] },
  concern: {
    Dryness: ["dry skin", "hydrating", "hydration", "moisturizing", "moisturising"], Oiliness: ["oily skin", "mattifying", "oil control"], Acne: ["acne", "blemish", "pimple", "حب الشباب"], Ageing: ["anti aging", "anti ageing", "antiaging", "anti wrinkle", "wrinkle", "firming", "lifting"],
    "Dark spots": ["dark spot", "brightening", "whitening", "pigmentation", "تفتيح"], Dullness: ["glow", "radiance", "illuminating"], Sensitivity: ["sensitive", "soothing", "calming"], Blackheads: ["blackhead", "pore"],
  },
  ingredient: {
    "Hyaluronic acid": ["hyaluronic"], "Argan oil": ["argan", "ارغان"], "Coconut oil": ["coconut", "جوز الهند"], "Olive oil": ["olive", "زيتون"], "Shea butter": ["shea"], "Aloe vera": ["aloe"], Keratin: ["fitokeratin"], Macadamia: ["macademia"],
    "Castor oil": ["castor"], Rosemary: ["rosemary"], "Tea tree": ["tea tree"], Collagen: ["كولاجين"],
  },
  bodyarea: { Face: ["facial"], Eyes: ["eye", "eyelid"], Lips: ["lip"], Hands: ["hand"], Feet: ["foot", "feet"], "Neck and shoulders": ["neck", "shoulder"], "Full body": ["full body"] },
  freefrom: {
    Fragrance: ["fragrance free", "perfume free", "unscented", "بدون عطر"], Parabens: ["paraben free", "no parabens"], Sulphates: ["sulfate free", "sulphate free", "sls free"], Alcohol: ["alcohol free", "بدون كحول"], Silicones: ["silicone free"],
  },
  makeuptype: {
    Lashes: ["lash", "eyelash", "false lash"], Eyeliner: ["liner", "kajal", "khol", "kohl", "كحل", "ايلاينر"], Eyebrows: ["eyebrow", "brow", "حاجب"], Eyeshadow: ["eye shadow", "eye palette", "shadow", "ايشادو", "ظلال"], "Lip gloss": ["gloss", "lip oil"], "Lip liner": ["lip pencil"],
    Lipstick: ["lip stick", "lip tint", "روج"], Foundation: ["cc cream", "bb cream", "skin tint", "فاونديشن"], Primer: ["setting spray"], "Highlighter and bronzer": ["contour", "face palette", "هايلايتر"], Blush: ["cheek tint", "بلشر"], Nails: ["nail", "nail polish", "nail tip", "مناكير"],
    "Makeup remover": ["make up remover", "remover wipe", "micellar"], Sponge: ["beauty blender", "puff"], "Makeup set": ["makeup kit", "make up kit", "makeup tattoo kit"], Brush: ["brush", "brush set", "فرش مكياج"],
  },
  finish: { Matte: ["matt", "مات"], Glossy: ["gloss", "shine"], Shimmer: ["glitter", "metallic"], Natural: ["natural finish"] },
  coverage: { Full: ["full coverage"], Medium: ["medium coverage"], Light: ["light coverage", "sheer"] },
  waterproof: { Yes: ["waterproof", "water proof", "water resistant", "مقاوم للماء", "ضد الماء"] },
  longlasting: { Yes: ["long lasting", "longlasting", "long wear", "24h", "طويل الثبات"] },
  hairproduct: {
    "Hair dryer": ["blow dryer", "hairdryer", "سشوار"], Straightener: ["flat iron", "hair straightener", "ستريتنر"], Curler: ["curling iron", "curling wand", "hair roller"], "Brush and comb": ["brush", "comb", "مشط"], Conditioner: ["conditioning", "كونديشنر"],
    "Hair colour": ["hair dye", "hair color", "coloring cream", "bleach", "oxidant", "developer"], "Hair mask": ["mask", "ماسك"], "Leave-in and spray": ["leave in", "spray", "mist", "heat protector", "potion"], Treatment: ["thickening fiber", "thickening fibre", "steamer", "elixir", "botox", "protein", "filler", "keratin treatment", "ampoule", "elixir", "booster"],
    Styling: ["hair wax", "hair gel", "mousse", "paste", "pomade", "wax", "hair spray", "gel"], "Hair oil": ["oil"], "Hair cream": ["cream"], "Hair accessories": ["hair extension", "extension", "turban", "scissors", "crease clip", "hair clip", "hair band", "headband", "scrunchie", "hair net", "hair tie", "extension", "stand"], "Hair set": ["kit", "set"], Shampoo: ["cleanser"],
    Serum: ["سيرم"],
  },
  hairtype: {
    Straight: ["straight hair"], Wavy: ["wavy", "waves"], Curly: ["curl", "curly", "كيرلي"], Dry: ["dry hair", "شعر جاف"], Oily: ["oily hair", "oily scalp"], Damaged: ["damaged", "damage", "repair", "reborn", "شعر تالف"],
    "Colour-treated": ["colored hair", "coloured hair", "color plus", "post color", "lucent color", "color protect", "blonde", "شعر مصبوغ"], "All hair types": ["all hair type"],
  },
  hairconcern: {
    "Hair loss": ["hair loss", "hair fall", "anti hair loss", "loss control", "تساقط الشعر"], Dandruff: ["dandruff", "قشرة"], Frizz: ["frizz", "smooth", "smoothing", "الهيشان"], Dryness: ["hydrating", "hydra", "moisture", "moisturizing"], Damage: ["repair", "damage", "damaged", "plex", "reborn", "restructuring"],
    "Yellow tones": ["no yellow", "anti yellow", "purple", "blonde cold", "silver shampoo"], Volume: ["volumizing", "volumising", "thickening", "densifying"], "Split ends": ["split end"],
  },
  salon: { Yes: ["salon", "صالون"] },
  scenttype: { "Body mist": ["body spray"], "Bakhoor and incense": ["oud chips", "عود معطر"], "Home fragrance": ["room spray", "diffuser", "reed diffuser", "معطر"], "Perfume oil": ["attar", "دهن عود", "مخلط"], Perfume: ["parfum", "eau de parfum", "eau de toilette", "cologne", "edp", "edt", "عطور"] },
  concentration: { "Eau de parfum": ["eau de parfum", "edp", "او دو بارفان", "او دي بارفان"], "Eau de toilette": ["eau de toilette", "edt", "او دو تواليت"], "Eau de cologne": ["eau de cologne", "edc", "cologne"], Parfum: ["extrait", "extrait de parfum", "parfum", "elixir"], Oil: ["perfume oil", "attar", "oil", "دهن"], Bakhoor: ["bakhoor", "بخور"] },
  notes: { Woody: ["wood", "sandalwood"], Floral: ["flower", "rose", "jasmine", "ورد", "ياسمين"], Citrus: ["orange", "lemon", "bergamot"], Spicy: ["spice", "saffron", "زعفران"] },
  scent: { Citrus: ["lime", "lemongrass", "tangerine", "orange", "lemon", "grapefruit"], Mint: ["peppermint", "spearmint"], Unscented: ["fragrance free", "unscented"], Coconut: ["جوز هند"], Floral: ["flower"], Oud: ["bakhoor"] },
  caretype: {
    "Hair removal": ["wax", "depilatory", "epilator", "sugaring", "hair remover", "شمع"], Shaving: ["razor", "shave", "beard", "trimmer", "aftershave", "after shave", "ماكينة حلاقة", "شفرة"], Deodorant: ["deo", "antiperspirant"], "Oral care": ["toothpaste", "toothbrush", "mouthwash", "floss", "معجون اسنان", "فرشاة اسنان"],
    "Body scrub": ["scrub", "sugar scrub", "loofah", "exfoliating glove"], "Foot care": ["foot", "pedicure", "callus", "heel"], "Hand care": ["hand cream", "hand lotion"], "Nail care": ["nail", "manicure", "cuticle"], "Tweezers and scissors": ["tweezer", "scissor", "nipper", "clipper", "blackhead remover"],
    Massage: ["massager"], "Body lotion": ["lotion", "body butter", "body cream", "body moisturizer"], "Body oil": ["massage oil", "raw coconut oil"], Soap: ["hand wash"], "Body wash": ["shower gel", "shower cream", "bath"], Set: ["kit"],
    /* automotive's own */
    "Tyre shine": ["tire shine", "tyre dressing"], "Pressure washer": ["foam gun"], "Interior cleaner": ["dashboard cleaner"],
  },
  carepower: { Mains: ["electric"] },
  for: { Women: ["woman", "ladies", "female", "her", "نسائي", "نسائية"], Men: ["man", "male", "him", "gents", "رجالي", "رجالية"], Girls: ["girl", "بناتي"], Boys: ["boy", "ولادي"] },

  /* ------------------------------------------------------------- style --- */
  womenstype: { Abaya: ["عبايه", "عبايات"], "Jalabiya and kaftan": ["daraa", "دراعة"], Dress: ["gown", "فساتين"], "T-shirt": ["t shirt", "tshirt", "tee", "تي شيرت"], Trousers: ["pants", "leggings"], "Jacket and coat": ["blazer", "cardigan"], Knitwear: ["sweater", "jumper"], Sleepwear: ["pyjama", "pajama", "nightgown", "بيجاما"], Lingerie: ["bra", "underwear"], Blouse: ["top"] },
  menstype: { "Dishdasha and thobe": ["dishdasha", "thobe", "kandura"], "Polo shirt": ["polo"], "T-shirt": ["t shirt", "tshirt", "tee", "تي شيرت"], Trousers: ["pants", "chinos"], Suit: ["blazer"], "Underwear and socks": ["boxer", "vest", "سروال"], Sleepwear: ["pyjama", "pajama", "بيجاما"], "Hoodie and sweatshirt": ["sweater"] },
  kidstype: { "T-shirt": ["t shirt", "tshirt", "tee", "تي شيرت"], Trousers: ["pants", "jeans"], Sleepwear: ["pyjama", "pajama", "بيجاما"], Jacket: ["coat"], "Traditional wear": ["dishdasha", "daraa", "دراعة", "دشداشة"], Shoes: ["trainer", "sneaker"] },
  shoetype: { Trainers: ["sneaker", "running shoe", "جوتي", "سنيكرز"], Slippers: ["slide", "flip flop", "شبشب"], Boots: ["boot"], Heels: ["high heel", "pump", "stiletto"], Loafers: ["moccasin"], Flats: ["ballerina", "ballet flat"], "Formal shoes": ["oxford", "derby"] },
  bagtype: { Backpack: ["back pack"], Crossbody: ["cross body", "sling"], Luggage: ["suitcase", "trolley", "carry on"], "Travel bag": ["duffel", "duffle", "weekender"], Wallet: ["purse", "بوك"], "Card holder": ["cardholder"], Handbag: ["hand bag", "satchel"], Tote: ["tote bag"] },
  sportstype: { Swimwear: ["swimsuit", "burkini", "swim short", "بوركيني", "مايوه"], Leggings: ["tights"], Trousers: ["joggers", "track pants"], "T-shirt and top": ["t shirt", "tee", "tank top"] },
  sleeve: { Sleeveless: ["sleeveless", "بدون اكمام"], Short: ["short sleeve", "half sleeve"], "Three-quarter": ["3/4 sleeve"], Long: ["long sleeve", "full sleeve", "كم طويل"] },
  garmentlength: { Mini: ["mini dress", "mini skirt"], Midi: ["midi"], Maxi: ["maxi"], "Knee length": ["knee length"] },
  neckline: { "V-neck": ["v neck"], "Round neck": ["round neck", "crew neck"], "High neck": ["high neck", "turtleneck", "turtle neck"], Collared: ["collared"], "Off-shoulder": ["off shoulder"] },
  fit: { Slim: ["slim fit", "skinny"], Regular: ["regular fit"], Relaxed: ["relaxed fit", "loose"], Oversized: ["oversized", "oversize"] },
  pattern: { Plain: ["solid"], Striped: ["stripe"], Checked: ["check", "plaid"], Floral: ["flower", "ورود"], Printed: ["print", "graphic"], Embroidered: ["embroidery", "تطريز"] },
  heel: { High: ["high heel", "stiletto"], Low: ["low heel", "kitten heel"], Medium: ["mid heel", "block heel"], Flat: ["flat"] },
  bagsize: { Mini: ["mini"], Small: ["small"], Medium: ["medium"], Large: ["large"] },
  material: {
    Wood: ["wooden", "oak", "walnut", "beech", "teak", "خشبي"], "Stainless steel": ["inox", "steel", "ستيل"], "Non-stick": ["nonstick", "teflon", "تيفال"], "Cast iron": ["castiron"], Aluminium: ["aluminum", "المنيوم"], "Faux leather": ["pu leather", "vegan leather", "artificial leather"], Leather: ["جلدي", "genuine leather"],
    Cotton: ["قطني"], Microfibre: ["microfiber"], Polyester: ["poly"], "Carbon fibre": ["carbon fiber"], Elastane: ["spandex", "lycra"], Marble: ["رخامي"], Metal: ["iron", "steel", "معدني"], Fabric: ["upholstered", "linen"], Steel: ["stainless"],
  },
  metal: { Gold: ["18k", "21k", "22k", "24k", "18 karat", "21 karat"], "Gold plated": ["gold plated"], "Sterling silver": ["925", "sterling", "فضة"], "Rose gold": ["rose gold"] },
  stone: { Zirconia: ["cubic zirconia", "cz", "زركونيا"], Pearl: ["لولو"], "Natural stone": ["agate", "عقيق"] },
  wearfor: { Everyday: ["casual", "daily"], Evening: ["party", "formal", "wedding", "سواريه"], Sport: ["running", "gym"], Work: ["office"], Travel: ["travel"] },
  season: { Summer: ["صيف"], Winter: ["شتاء", "thermal"], "All year": ["all season"] },

  /* ----------------------------------------------------------- grocery --- */
  organic: { Yes: ["organic", "bio", "عضوي", "عضوية"] },
  diet: { "Sugar free": ["sugar free", "no sugar", "zero sugar", "no added sugar", "خال من السكر"], "Gluten free": ["gluten free", "بدون غلوتين"], "Low fat": ["skimmed", "fat free", "light", "خالي الدسم"], Vegan: ["plant based"], Halal: ["halal"] },
  storage: { Frozen: ["frozen", "مجمد"], Chilled: ["fresh", "chilled"], Ambient: ["ambient"] },
  freshtype: { Fruit: ["apple", "banana", "orange", "mango", "grape", "berry", "تفاح", "موز", "برتقال", "مانجو"], Vegetables: ["tomato", "potato", "onion", "cucumber", "carrot", "طماطم", "بطاط", "بصل", "خيار", "جزر"], Herbs: ["parsley", "coriander", "mint", "بقدونس", "كزبرة"], Salad: ["lettuce", "خس"] },
  pantrytype: { Rice: ["basmati", "عيش"], Pasta: ["spaghetti", "macaroni", "noodle"], "Flour and baking": ["flour", "baking powder", "yeast"], "Oil and ghee": ["sunflower oil", "corn oil", "cooking oil", "ghee"], Spices: ["pepper", "salt", "turmeric", "cumin", "ملح", "فلفل"], Sauces: ["ketchup", "mayonnaise", "tomato paste"], Pulses: ["lentil", "chickpea", "bean", "عدس", "حمص"], "Breakfast cereal": ["oat", "cornflake", "شوفان"], "Canned food": ["tuna", "تونة"] },
  dairytype: { Eggs: ["egg"], Cream: ["qishta"], Yoghurt: ["yogurt", "روب"], Milk: ["حليب"] },
  snacktype: { Chips: ["crisps", "بطاطس شيبس"], Biscuits: ["cookie"], Nuts: ["almond", "cashew", "pistachio", "لوز", "كاجو", "فستق"], Sweets: ["candy", "gummy", "halwa"], Dates: ["تمر"] },
  drinktype: { "Soft drink": ["cola", "soda", "pepsi"], Water: ["مياه"], "Energy drink": ["red bull"], Coffee: ["arabica"] },
  meattype: { Shrimp: ["prawn"], Fish: ["salmon", "hamour", "zubaidi"], Lamb: ["mutton"], Beef: ["veal", "steak", "mince"] },

  /* ------------------------------------------------ health & wellness --- */
  supplement: { Multivitamin: ["multi vitamin"], "Vitamin D": ["vitamin d3", "d3"], "Vitamin B": ["b12", "b complex", "vitamin b12"], "Omega 3": ["fish oil", "omega"], Probiotics: ["probiotic"], "Vitamin C": ["فيتامين سي"] },
  form: { Tablets: ["tablet", "حبوب"], Capsules: ["capsule", "softgel"], Gummies: ["gummy"], Liquid: ["syrup", "شراب"], Spray: ["spray"], Wipes: ["wipe"] },
  goal: { Immunity: ["immunity", "immune", "مناعة"], Energy: ["energy", "طاقة"], "Hair and nails": ["hair skin nails", "hair and nails", "biotin"], "Bones and joints": ["joint", "bone", "عظام"], Sleep: ["sleep", "melatonin", "نوم"], Digestion: ["digestion", "digestive", "gut"], Heart: ["heart"] },
  suits: { Women: ["women", "woman", "نساء"], Men: ["men", "man", "رجال"], Children: ["kids", "children", "junior", "اطفال"], Pregnancy: ["pregnancy", "prenatal", "حوامل"], Adults: ["adult"], "50 and over": ["50"] },
  flavour: { Unflavoured: ["unflavored", "unflavoured"], Berry: ["blueberry", "raspberry"], "Cookies and cream": ["cookies cream", "cookies n cream"] },
  nutritiontype: { "Mass gainer": ["gainer"], "Whey isolate": ["isolate", "iso"], "Whey protein": ["whey", "protein powder", "واي"], "BCAA and amino acids": ["bcaa", "amino", "eaa"], "Pre-workout": ["pre workout", "preworkout"], "Fat burner": ["burner", "carnitine"], "Protein bar": ["protein bar"] },
  devicetype: { "Blood pressure monitor": ["blood pressure", "bp monitor"], "Glucose monitor": ["glucometer", "glucose", "test strip"], "Pulse oximeter": ["oximeter"], Nebuliser: ["nebulizer"], Scales: ["scale", "body scale"], "Support and brace": ["knee support", "back support", "brace"], Thermometer: ["ثرمومتر"] },
  measures: { Arm: ["upper arm", "arm"], Wrist: ["wrist"], Finger: ["finger", "fingertip"], Forehead: ["forehead", "infrared"], Ear: ["ear"] },
  digital: { Yes: ["digital", "رقمي"] },
  bluetooth: { Yes: ["bluetooth", "app", "smart", "بلوتوث"] },
  powersource: { Battery: ["battery"], Mains: ["electric"], Rechargeable: ["usb"], Cordless: ["cordless", "li ion", "lithium"], Corded: ["corded"] },
  aidtype: { "First aid kit": ["first aid"], Plasters: ["plaster", "band aid"], Antiseptic: ["betadine", "dettol"], Sanitiser: ["sanitizer"], "Masks and gloves": ["face mask", "glove"], "Hot and cold pack": ["ice pack", "gel pack"] },
  eyetype: { "Contact lenses": ["contact lens", "lens", "lenses", "عدسات"], "Lens solution": ["solution"], "Eye drops": ["eye drop"] },
  wear: { Daily: ["daily", "1 day", "one day"], Monthly: ["monthly"], Yearly: ["yearly", "annual"] },
  wellnesstype: { Diffuser: ["humidifier"], "Essential oil": ["aromatherapy"], "Sleep aid": ["sleep mask", "white noise"] },

  /* -------------------------------------------------------------- baby --- */
  diapertype: { Diapers: ["diaper", "nappy", "nappies", "pampers", "حفاظات", "حفاضة"], "Diaper pants": ["diaper pants", "nappy pants"], Wipes: ["wipe", "baby wipe"] },
  feedingtype: { "Bottle steriliser": ["sterilizer", "steriliser"], "Feeding bottle": ["baby bottle", "milk bottle"], Pacifier: ["soother", "dummy"], "Formula milk": ["infant formula", "formula"], "Training cup": ["sippy cup", "straw cup"], "Plate and spoon": ["bowl"], "High chair": ["highchair"] },
  bpafree: { Yes: ["bpa free"] },
  anticolic: { Yes: ["anti colic", "anticolic"] },
  strollertype: { Stroller: ["pram", "buggy", "pushchair"], "Double stroller": ["twin stroller"], "Baby carrier": ["carrier", "sling"], "Car seat": ["carseat", "booster seat"] },
  foldable: { Yes: ["foldable", "folding", "fold", "قابل للطي", "قابلة للطي"] },
  isofix: { Yes: ["isofix"] },
  reclines: { Yes: ["lie flat", "lies flat", "reclining", "newborn"] },
  nurserytype: { "Baby monitor": ["monitor"], "Crib and cot": ["bassinet", "moses basket"], "Baby swing": ["rocker", "bouncer"], "Night light": ["night lamp"], Playpen: ["play yard"], Storage: ["organizer"] },
  babycaretype: { "Baby shampoo": ["shampoo"], "Baby lotion": ["lotion", "cream"], "Baby oil": ["oil"], "Rash cream": ["diaper rash", "nappy cream"], "Baby powder": ["powder"], "Bath tub": ["bathtub"], "Baby soap": ["soap", "body wash", "baby wash"] },
  babyskin: { Sensitive: ["sensitive"], Dry: ["dry skin", "eczema"] },
  babyweartype: { Bodysuit: ["onesie", "vest"], Sleepsuit: ["pyjama", "pajama"], Swaddle: ["blanket"], "Clothing set": ["set", "outfit"], "Socks and shoes": ["bootie"] },

  /* ------------------------------------------------------------- toys --- */
  dolltype: { "Doll house": ["dollhouse"], "Action figure": ["figure", "figurine"], "Plush toy": ["plush", "teddy", "stuffed", "soft toy"], Doll: ["barbie", "باربي"] },
  buildtype: { "Building bricks": ["lego", "brick", "block", "ليغو", "مكعبات"], "Magnetic tiles": ["magnetic", "magna"], "Train set": ["train"] },
  gametype: { "Jigsaw puzzle": ["puzzle", "jigsaw", "بازل"], "Card game": ["card", "uno", "اونو"], "Board game": ["monopoly", "scrabble", "مونوبولي"] },
  playtype: { "Electric ride-on": ["ride on"], Bike: ["bicycle", "balance bike"], "Swing and slide": ["swing", "slide"], "Water toys": ["water gun", "pool", "bubble"], "Tent and playhouse": ["play tent", "playhouse"] },
  rctype: { Car: ["rc car"], Drone: ["quadcopter"] },
  camera: { Yes: ["camera", "كاميرا"] },
  learningtype: { "Science kit": ["science", "stem"], "Alphabet and numbers": ["alphabet", "letters", "حروف"], "Musical toy": ["musical", "piano", "drum"], "Tablet and electronic": ["learning tablet"] },
  teaches: { Numbers: ["number", "math", "counting"], Letters: ["alphabet", "letter", "حروف"], Science: ["science", "stem"], Music: ["music", "musical", "piano"], "Motor skills": ["montessori", "motor skill"] },
  batteries: { Included: ["batteries included"], "Not included": ["batteries not included"], "Not needed": ["no batteries"] },

  /* ------------------------------------------------------------ sports --- */
  gymtype: { "Exercise bike": ["spinning bike", "stationary bike"], "Weight plate": ["plate", "barbell"], "Yoga mat": ["exercise mat"], "Skipping rope": ["jump rope"], "Home gym": ["multi gym", "smith machine"], "Resistance band": ["resistance loop"], Dumbbell: ["dumbell", "دمبلز"], "Gloves and support": ["gym glove", "wrist wrap", "lifting belt"] },
  level: { Beginner: ["beginner"], Professional: ["professional"], Intermediate: ["intermediate"] },
  biketype: { "Electric bike": ["e bike", "ebike"], "Mountain bike": ["mtb"], "Kids' bike": ["kids bike"], "Folding bike": ["foldable bike"], Bike: ["bicycle"], "Bike accessories": ["bike light", "bike lock", "bike pump"] },
  camptype: { "Cool box": ["cooler", "ice box"], Grill: ["bbq", "charcoal grill"], "Lantern and torch": ["flashlight", "headlamp", "كشاف"], "Camping chair and table": ["camping chair", "camping table", "folding chair"], "Camping stove": ["gas stove"] },
  sport: { Football: ["soccer"], Padel: ["بادل"], "Table tennis": ["ping pong"], "Gym and training": ["training", "gym", "workout"], Running: ["runner"], Swimming: ["swim"], "Padel and tennis": ["tennis", "padel"] },
  gear: { Racket: ["racquet"], "Gloves and guards": ["glove", "shin guard", "knee pad"], Shoes: ["boot", "cleat"] },
  watertype: { "Paddle board": ["paddleboard", "sup"], "Snorkel set": ["snorkel", "diving mask"], Goggles: ["goggle"], Fins: ["flipper"], Pool: ["inflatable pool"], Float: ["swim ring", "arm band"] },
  fishingtype: { "Fishing set": ["fishing combo", "rod and reel"], Rod: ["fishing rod"], Reel: ["fishing reel"], "Lure and bait": ["jig"], Line: ["fishing line", "braided line"], Net: ["fishing net"] },

  /* -------------------------------------------------------- automotive --- */
  cartype: { "Phone holder": ["phone mount", "car mount"], "Floor mat": ["car mat"], Sunshade: ["sun shade"], "Car organiser": ["car organizer", "trunk organizer"], "Air freshener": ["car perfume", "معطر"], "Steering cover": ["steering wheel cover"], "Seat cover": ["seat protector"] },
  fits: { Universal: ["universal", "all cars"], "Mercedes-Benz": ["mercedes"], Toyota: ["land cruiser", "prado", "camry"], Nissan: ["patrol"], Chevrolet: ["chevy", "tahoe"], GMC: ["yukon"] },
  cargadget: { "Dash cam": ["dashcam", "dash camera"], "Jump starter": ["booster cable"], "Tyre inflator": ["tire inflator", "air pump", "air compressor"], "Car screen": ["android auto", "carplay", "head unit"], "GPS tracker": ["tracker"], Inverter: ["power inverter"], "Car speaker": ["subwoofer"] },
  carlink: { "Wi-Fi": ["wifi", "wi fi"] },
  parttype: { Tyre: ["tire"], "Brake pads": ["brake pad"], Light: ["headlight", "bulb"], Wiper: ["wiper blade"], Wheel: ["alloy wheel"], Filter: ["oil filter", "air filter"] },
  oiltype: { "Engine oil": ["motor oil"], "Transmission oil": ["gear oil", "atf", "transmission fluid"], Coolant: ["antifreeze", "radiator"] },
  oilbase: { "Fully synthetic": ["full synthetic", "synthetic"], "Semi-synthetic": ["semi synthetic"] },

  /* ------------------------------------------------------------- tools --- */
  tooltype: { Drill: ["دريل", "hammer drill"], "Angle grinder": ["grinder"], Saw: ["circular saw", "jigsaw"], "Rotary hammer": ["demolition hammer"], Compressor: ["air compressor"], Welder: ["welding machine"], "Tool set": ["combo kit", "tool kit"], "Impact driver": ["impact wrench"] },
  batteryincluded: { Yes: ["with battery", "battery included", "2 batteries"] },
  brushless: { Yes: ["brushless"] },
  userlevel: { Professional: ["professional", "industrial"], "Home use": ["home use"] },
  handtype: { "Tool kit": ["tool set"], Wrench: ["spanner", "socket set"], Pliers: ["plier"], "Tape measure": ["measuring tape"], "Knife and cutter": ["utility knife", "cutter"], "Tool box": ["toolbox"] },
  gardentype: { Sprinkler: ["irrigation"], Seeds: ["seed"], "Soil and fertiliser": ["fertilizer", "potting soil"], "Plant pot": ["planter", "flower pot"], "Garden tools": ["garden tool", "pruner", "shovel", "rake"], "Artificial grass": ["artificial turf"] },
  electrictype: { "Extension lead": ["extension cord", "power strip", "توصيلة"], Bulb: ["light bulb", "led bulb"] },
  painttype: { "Roller and brush": ["paint brush", "paint roller"], "Wall paint": ["emulsion", "interior paint", "exterior paint"], "Putty and filler": ["filler"], Tape: ["masking tape"] },
  paintbase: { "Water based": ["water based", "acrylic"], "Oil based": ["oil based", "enamel"] },
  safetytype: { "Smart lock": ["digital lock", "fingerprint lock"], Lock: ["padlock", "door lock"], Safe: ["safe box"], "Smoke detector": ["smoke alarm"], Alarm: ["siren", "alarm system"], Gloves: ["glove"], "Helmet and vest": ["safety vest"], "Security camera": ["cctv"] },
  unlock: { Code: ["pin code", "keypad"], Phone: ["app"], Card: ["rfid"] },

  /* -------------------------------------------------------------- pets --- */
  cattype: { Litter: ["cat litter", "cat sand"], "Wet food": ["pouch", "canned"], "Dry food": ["kibble", "dry cat food"], Treats: ["treat", "snack"], Scratcher: ["scratching post", "cat tree"], Toy: ["cat toy"], "Bowl and fountain": ["water fountain", "feeder"], Grooming: ["brush", "shampoo"] },
  dogtype: { "Wet food": ["pouch", "canned"], "Dry food": ["kibble", "dry dog food"], Treats: ["treat", "snack", "chew"], "Leash and harness": ["leash", "harness", "lead"], Bowl: ["feeder"], Grooming: ["brush", "shampoo"] },
  birdtype: { "Seed and food": ["bird seed", "bird food"], "Toy and perch": ["perch", "bird toy"] },
  fishtype: { "Fish food": ["flakes", "pellets"], Aquarium: ["fish tank"], "Filter and pump": ["aquarium filter", "air pump"], Decoration: ["gravel", "ornament"], "Water care": ["water conditioner"] },
  smalltype: { "Cage and hutch": ["cage", "hutch"], Bedding: ["shavings"] },
  lifestage: { Young: ["kitten", "puppy", "junior"], Adult: ["adult"], Senior: ["senior", "7+"], "All ages": ["all ages", "all life stages"] },
  special: { Sterilised: ["sterilized", "neutered"], "Hairball control": ["hairball"], "Sensitive stomach": ["sensitive digestion"], "Grain free": ["grain free"] },
  breedsize: { Small: ["small breed", "mini"], Medium: ["medium breed"], Large: ["large breed", "maxi", "giant"] },

  /* ----------------------------------------------- books & stationery --- */
  language: { Arabic: ["بالعربية", "عربي"], English: ["انجليزي"] },
  genre: {
    Fiction: ["novel", "رواية"], Religion: ["islam", "quran", "islamic", "قران", "اسلامي"], "Self-help": ["self help", "habits"], Biography: ["memoir"], Cooking: ["cookbook"], Poetry: ["poem", "ديوان"],
    Shooter: ["call of duty", "battlefield"], Sports: ["fifa", "fc 25", "fc 26", "nba"], Racing: ["gran turismo", "forza", "f1"],
  },
  cover: { Hardcover: ["hard cover", "hardback"], Paperback: ["soft cover", "softcover"], Spiral: ["wire bound"] },
  kidsbooktype: { "Colouring book": ["coloring book"], "Story book": ["story", "storybook", "قصص"] },
  schooltype: { "School bag": ["school backpack", "شنطة مدرسية"], "Eraser and sharpener": ["eraser", "sharpener"], "Pencil case": ["pencil pouch"] },
  officetype: { "Printer paper": ["copy paper", "a4 paper"], "Ink and toner": ["ink cartridge", "toner"], "Folder and file": ["binder"], "Sticky notes": ["post it"], "Desk organiser": ["desk organizer"] },
  pentype: { "Planner and diary": ["planner", "diary", "journal"], Pen: ["ballpoint", "gel pen"] },
  ruling: { Lined: ["ruled"], Dotted: ["dot grid"], Squared: ["grid"] },
  arttype: { Watercolour: ["watercolor"], "Acrylic paint": ["acrylic"], "Crayon and colouring": ["crayon", "colouring pencil", "coloring pencil", "colored pencil"], Sketchbook: ["sketch book"], "Craft kit": ["craft"] },
};
