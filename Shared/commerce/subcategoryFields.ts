/**
 * The rows each subcategory adds to its department's, and the filters its
 * page offers — on the owner's word: "in any subcategory, it must show
 * filter options specific to that category only. So for mobile phones as an
 * example, it should show all the filters for mobile phones", and later that
 * they "should be professional and broad".
 *
 * A department's own rows (`ATTRIBUTE_SCHEMA`) are what every product in it
 * is asked; these are what a phone is asked and a camera is not. The product
 * editor offers them once the product's Type names the subcategory
 * (`fieldsFor(department, sub)`), and a subcategory's page draws exactly
 * these as its own filters, in this order: what a shopper compares that kind
 * of thing on, the deciding ones first.
 *
 * **A key means one thing within a department.** `fieldFor(department, key)`
 * finds a row by its key across the department and every subcategory of it —
 * which is how a product page labels a row without knowing the subcategory —
 * so a key used twice in one department is the same field, word for word
 * (`subcategoryFields.test.ts` holds it). Two departments may use one key for
 * different things: Electronics' storage is gigabytes and Grocery's is how a
 * thing is kept.
 *
 * **What a filter offers is part of the row** (`filterFields.ts`). `options`
 * are the only answers there are, in the editor and the filter alike;
 * `choices` are the answers a filter always offers for a row a seller types
 * (a phone's 128, 256 and 512 GB), the seller's own kept beside them;
 * `ranges` cut a number into bands (a screen under 6 inches, 6 to 6.4 …), and
 * may differ between subcategories, a perfume's bottle being a tenth of a
 * shampoo's; `colours` are the shop's colour families, drawn as swatches.
 * None of the four changes what the editor asks or what is stored.
 *
 * **A variant's option counts as the row it names, and so does what the
 * title says.** A phone sold in 128 GB and 256 GB keeps its storage as
 * variants, not a row, and a seller who records nothing still writes "8 MP
 * Dome Camera" in the name. `productFacts.ts` reads all three, on the server.
 */
import type { AttributeField } from "./attributeSchema.js";

type Pair = readonly [english: string, arabic: string];

/** A row with a few answers and no others. */
function pick(key: string, label: string, labelAr: string, answers: readonly Pair[], more: Partial<AttributeField> = {}): AttributeField {
  return { key, label, labelAr, options: answers.map(([english]) => english), optionsAr: answers.map(([, arabic]) => arabic), ...more };
}

/** A row a seller types, with the answers its filter always offers. */
function offer(key: string, label: string, labelAr: string, answers: readonly Pair[], more: Partial<AttributeField> = {}): AttributeField {
  return { key, label, labelAr, choices: answers.map(([english]) => english), choicesAr: answers.map(([, arabic]) => arabic), ...more };
}

/** What kind of thing it is within the subcategory: one answer a product, the first of these its title names. */
function kind(key: string, answers: readonly Pair[]): AttributeField {
  return pick(key, "Product type", "نوع المنتج", answers, { single: true });
}

/** Yes or no. */
function yes(key: string, label: string, labelAr: string): AttributeField {
  return pick(key, label, labelAr, [["Yes", "نعم"], ["No", "لا"]]);
}

/** A number with a unit, cut into bands or offered as the sizes it comes in. */
function amount(key: string, label: string, labelAr: string, unit: string, more: Partial<AttributeField> = {}): AttributeField {
  return { key, label, labelAr, unit, ...more };
}

/* Rows several departments ask in the same words. Each department keeps its
   own copy of any it uses, so a key means one thing inside it. */
const colour: AttributeField = { key: "colour", label: "Colour", labelAr: "اللون", colours: true, aliases: ["Color", "Colors", "Colours", "لون", "الألوان"] };
const size: AttributeField = { key: "size", label: "Size", labelAr: "المقاس", aliases: ["Sizes", "المقاسات", "مقاس"] };
const clothesSize: AttributeField = { ...size, choices: ["XS", "S", "M", "L", "XL", "XXL", "3XL", "4XL"] };
const shoeSize: AttributeField = { ...size, choices: ["36", "37", "38", "39", "40", "41", "42", "43", "44", "45", "46"] };
const forWhom = pick("for", "For", "لمن", [["Women", "نساء"], ["Men", "رجال"], ["Unisex", "للجنسين"], ["Girls", "بنات"], ["Boys", "أولاد"]], { aliases: ["Gender", "الجنس"] });
const babyAge = offer("age", "Age range", "العمر المناسب", [
  ["0–3 months", "0–3 أشهر"], ["3–6 months", "3–6 أشهر"], ["6–12 months", "6–12 شهراً"], ["12–24 months", "12–24 شهراً"], ["2–4 years", "2–4 سنوات"], ["4 years and over", "4 سنوات فأكثر"],
], { aliases: ["Age", "العمر"] });
const childAge = offer("age", "Age range", "العمر المناسب", [
  ["Under 2 years", "أقل من سنتين"], ["2–4 years", "2–4 سنوات"], ["5–7 years", "5–7 سنوات"], ["8–11 years", "8–11 سنة"], ["12 years and over", "12 سنة فأكثر"],
], { aliases: ["Age", "العمر"] });
const ingredientLabel = ["Ingredient", "المكوّن"] as const;

const material = (...answers: Pair[]): AttributeField => offer("material", "Material", "الخامة", answers);
const pattern = pick("pattern", "Pattern", "النقشة", [["Plain", "سادة"], ["Striped", "مخطط"], ["Checked", "كاروهات"], ["Floral", "زهور"], ["Printed", "مطبوع"], ["Embroidered", "مطرّز"]], { aliases: ["Print"] });
const wearFor = pick("wearfor", "Occasion", "المناسبة", [["Everyday", "يومي"], ["Work", "عمل"], ["Evening", "سهرة"], ["Sport", "رياضة"], ["Travel", "سفر"]]);
const season = pick("season", "Season", "الموسم", [["Summer", "صيفي"], ["Winter", "شتوي"], ["All year", "طوال السنة"]]);

/* --------------------------------------------------------- electronics --- */

const ram = amount("ram", "Memory", "الذاكرة", "GB", { aliases: ["RAM", "Ram Size", "الرام"] });
const storageGb = amount("storage", "Storage", "السعة التخزينية", "GB", { aliases: ["Capacity", "السعة", "التخزين"] });
const screen = amount("screen", "Screen size", "حجم الشاشة", "in", { step: 0.1, aliases: ["Screen", "Display", "الشاشة"] });
const os: AttributeField = { key: "os", label: "Operating system", labelAr: "نظام التشغيل", aliases: ["OS"] };
const processor: AttributeField = { key: "processor", label: "Processor", labelAr: "المعالج", aliases: ["CPU", "Chip"] };
const batteryCapacity = amount("batterycapacity", "Battery capacity", "سعة البطارية", "mAh");
const refreshRate = amount("refreshrate", "Refresh rate", "معدل تحديث الشاشة", "Hz");
const waterResistant = yes("waterresistant", "Water resistant", "مقاوم للماء");
const network = pick("network", "Network", "الشبكة", [["5G", "5G"], ["4G", "4G"]]);
const batteryLife = amount("battery", "Battery life", "عمر البطارية", "h", { ranges: [10, 20, 30, 50] });
const workswith = pick("workswith", "Works with", "يعمل مع", [["iPhone", "آيفون"], ["Android", "أندرويد"], ["iPhone and Android", "آيفون وأندرويد"]]);
const connection = pick("connection", "Connection", "التوصيل", [["Wireless", "لاسلكي"], ["Wired", "سلكي"]]);
const resolution = pick("resolution", "Resolution", "الدقة", [["HD", "HD"], ["Full HD", "Full HD"], ["2K", "2K"], ["4K", "4K"], ["8K", "8K"]]);

/* ------------------------------------------------------ home & kitchen --- */

const capacityL = amount("capacity", "Capacity", "السعة", "L", { step: 0.1 });
const powerW = amount("power", "Power", "القدرة", "W");
const pieces: AttributeField = { key: "pieces", label: "Pieces", labelAr: "عدد القطع" };
const room = pick("room", "Room", "الغرفة", [["Living room", "غرفة المعيشة"], ["Bedroom", "غرفة النوم"], ["Kitchen", "المطبخ"], ["Bathroom", "الحمّام"], ["Office", "المكتب"], ["Outdoor", "الخارج"]]);
const bedSize = pick("bedsize", "Bed size", "مقاس السرير", [["Single", "مفرد"], ["Double", "مزدوج"], ["Queen", "كوين"], ["King", "كينج"], ["Super king", "سوبر كينج"]]);
const styleOf = pick("look", "Style", "الطراز", [["Modern", "عصري"], ["Classic", "كلاسيكي"], ["Scandinavian", "إسكندنافي"], ["Industrial", "صناعي"], ["Traditional", "تراثي"]]);
const homeScent = offer("scent", "Scent", "الرائحة", [["Lavender", "لافندر"], ["Lemon", "ليمون"], ["Floral", "زهور"], ["Oud", "عود"], ["Vanilla", "فانيليا"], ["Unscented", "بدون رائحة"]]);
const dishwasher = yes("dishwasher", "Dishwasher safe", "آمن في غسالة الصحون");
const cordless = pick("cord", "Power source", "مصدر الطاقة", [["Corded", "سلكي"], ["Cordless", "لاسلكي"]]);

/* -------------------------------------------------------------- beauty --- */

const volumeMl = (...ranges: number[]): AttributeField => amount("volume", "Volume", "الحجم", "ml", { ranges });
const skinType = offer("skintype", "Skin type", "نوع البشرة", [["Dry", "جافة"], ["Oily", "دهنية"], ["Combination", "مختلطة"], ["Normal", "عادية"], ["Sensitive", "حساسة"], ["All skin types", "جميع أنواع البشرة"]]);
const freeFrom = pick("freefrom", "Free from", "خالٍ من", [["Fragrance", "العطور"], ["Parabens", "البارابين"], ["Sulphates", "الكبريتات"], ["Alcohol", "الكحول"], ["Silicones", "السيليكون"]]);
const formula = pick("formula", "Formula", "التركيبة", [["Liquid", "سائل"], ["Cream", "كريم"], ["Gel", "جل"], ["Powder", "بودرة"], ["Stick", "أصبع"], ["Spray", "بخاخ"]]);
const ingredient = (...answers: Pair[]): AttributeField => offer("ingredient", ...ingredientLabel, answers);
const beautyScent = offer("scent", "Scent", "الرائحة", [["Coconut", "جوز الهند"], ["Lavender", "لافندر"], ["Rose", "ورد"], ["Vanilla", "فانيليا"], ["Citrus", "حمضيات"], ["Mint", "نعناع"], ["Musk", "مسك"], ["Unscented", "بدون رائحة"]]);

/* ------------------------------------------------------------- grocery --- */

const origin = offer("origin", "Country of origin", "بلد المنشأ", [["Kuwait", "الكويت"], ["Saudi Arabia", "السعودية"], ["Egypt", "مصر"], ["Jordan", "الأردن"], ["India", "الهند"], ["Turkey", "تركيا"], ["Iran", "إيران"], ["Spain", "إسبانيا"], ["Australia", "أستراليا"], ["Brazil", "البرازيل"]]);
const keptHow: AttributeField = { key: "storage", label: "Storage", labelAr: "طريقة الحفظ", options: ["Ambient", "Chilled", "Frozen"], optionsAr: ["في درجة حرارة الغرفة", "مبرّد", "مجمّد"] };
const organic = yes("organic", "Organic", "عضوي");
const packSize: AttributeField = { key: "packsize", label: "Pack size", labelAr: "حجم العبوة" };
const foodWeight = amount("netweight", "Net weight", "الوزن الصافي", "g", { ranges: [250, 500, 1000, 5000] });
const diet = pick("diet", "Diet", "النظام الغذائي", [["Sugar free", "بدون سكر"], ["Gluten free", "خالٍ من الغلوتين"], ["Low fat", "قليل الدسم"], ["Vegan", "نباتي"], ["Keto", "كيتو"]]);

/* -------------------------------------------------- health & wellness --- */

const form = pick("form", "Form", "الشكل", [["Tablets", "أقراص"], ["Capsules", "كبسولات"], ["Powder", "بودرة"], ["Liquid", "سائل"], ["Gummies", "حلوى مضغ"]]);
const count: AttributeField = { key: "count", label: "Pack size", labelAr: "عدد الحبات" };
const flavour = (...answers: Pair[]): AttributeField => offer("flavour", "Flavour", "النكهة", answers, { aliases: ["Flavor"] });
const powerSource = pick("powersource", "Power source", "مصدر الطاقة", [["Battery", "بطارية"], ["Mains", "كهرباء"], ["Rechargeable", "قابل للشحن"]]);
const healthFor = pick("suits", "Suitable for", "مناسب لـ", [["Adults", "البالغين"], ["Women", "النساء"], ["Men", "الرجال"], ["Children", "الأطفال"], ["Pregnancy", "الحوامل"], ["50 and over", "50 سنة فأكثر"]]);
const healthDiet = pick("diet", "Diet", "النظام الغذائي", [["Sugar free", "بدون سكر"], ["Gluten free", "خالٍ من الغلوتين"], ["Vegan", "نباتي"], ["Halal", "حلال"]]);

/* ---------------------------------------------------------------- baby --- */

const babyCount: AttributeField = { key: "count", label: "Pack size", labelAr: "عدد القطع" };
const babySize = (...choices: string[]): AttributeField => ({ ...size, choices });
const foldable = yes("foldable", "Foldable", "قابل للطي");

/* ------------------------------------------------------- toys & games --- */

const batteries = pick("batteries", "Batteries", "البطاريات", [["Not needed", "لا تحتاج"], ["Included", "مرفقة"], ["Not included", "غير مرفقة"]]);
const character: AttributeField = { key: "character", label: "Character", labelAr: "الشخصية", aliases: ["Theme"] };
const toyMaterial = material(["Wood", "خشب"], ["Plastic", "بلاستيك"], ["Fabric", "قماش"], ["Metal", "معدن"]);
const players = offer("players", "Players", "عدد اللاعبين", [["1 player", "لاعب واحد"], ["2 players", "لاعبان"], ["2–4 players", "2–4 لاعبين"], ["5 players and over", "5 لاعبين فأكثر"]]);

/* -------------------------------------------------- sports & outdoors --- */

const weightKg = (...ranges: number[]): AttributeField => amount("weight", "Weight", "الوزن", "kg", { step: 0.1, ranges });
const level = pick("level", "Level", "المستوى", [["Beginner", "مبتدئ"], ["Intermediate", "متوسط"], ["Professional", "محترف"]]);
const sportsMaterial = material(["Steel", "فولاذ"], ["Aluminium", "ألمنيوم"], ["Carbon fibre", "ألياف الكربون"], ["Rubber", "مطاط"], ["Neoprene", "نيوبرين"], ["Polyester", "بوليستر"]);

/* ---------------------------------------------------------- automotive --- */

const fits = offer("fits", "Fits", "يناسب", [["Universal", "جميع السيارات"], ["Toyota", "تويوتا"], ["Nissan", "نيسان"], ["Honda", "هوندا"], ["Lexus", "لكزس"], ["GMC", "جي إم سي"], ["Chevrolet", "شيفروليه"], ["Ford", "فورد"], ["BMW", "بي إم دبليو"], ["Mercedes-Benz", "مرسيدس"]]);
const carVolume = amount("volume", "Volume", "الحجم", "L", { step: 0.1, ranges: [0.5, 1, 4, 5] });
const carVoltage = amount("voltage", "Voltage", "الجهد", "V", { choices: ["12", "24"] });
const placeInCar = pick("place", "Where it goes", "مكان الاستخدام", [["Interior", "داخل السيارة"], ["Exterior", "خارج السيارة"], ["Boot", "صندوق السيارة"], ["Engine", "المحرك"], ["Wheels", "العجلات"]]);

/* -------------------------------------------- tools & home improvement --- */

const voltage = (...choices: string[]): AttributeField => amount("voltage", "Voltage", "الجهد", "V", { choices });
const toolMaterial = material(["Steel", "فولاذ"], ["Aluminium", "ألمنيوم"], ["Plastic", "بلاستيك"], ["Wood", "خشب"], ["Rubber", "مطاط"], ["Brass", "نحاس"]);
const paintVolume = amount("volume", "Volume", "الحجم", "L", { step: 0.1, ranges: [1, 4, 10, 18] });
const useWhere = pick("place", "Use", "مكان الاستخدام", [["Indoor", "داخلي"], ["Outdoor", "خارجي"], ["Indoor and outdoor", "داخلي وخارجي"]]);

/* -------------------------------------------------------- pet supplies --- */

const lifeStage = pick("lifestage", "Life stage", "المرحلة العمرية", [["Young", "صغير"], ["Adult", "بالغ"], ["Senior", "كبير السن"], ["All ages", "جميع الأعمار"]]);
const petFlavour = flavour(["Chicken", "دجاج"], ["Beef", "لحم بقري"], ["Lamb", "لحم غنم"], ["Tuna", "تونة"], ["Salmon", "سلمون"], ["Fish", "سمك"]);
const petMaterial = material(["Plastic", "بلاستيك"], ["Metal", "معدن"], ["Wood", "خشب"], ["Glass", "زجاج"], ["Fabric", "قماش"]);

/* -------------------------------------------------- books & stationery --- */

const language = pick("language", "Language", "اللغة", [["Arabic", "العربية"], ["English", "الإنجليزية"], ["Arabic and English", "العربية والإنجليزية"]]);
const author: AttributeField = { key: "author", label: "Author", labelAr: "المؤلف" };
const pages: AttributeField = { key: "pages", label: "Pages", labelAr: "عدد الصفحات", ranges: [100, 200, 400] };
const cover = pick("cover", "Cover", "الغلاف", [["Hardcover", "غلاف مقوى"], ["Paperback", "غلاف ورقي"], ["Spiral", "سلك"]]);
const packOf: AttributeField = { key: "count", label: "Pack size", labelAr: "عدد القطع", ranges: [2, 6, 12, 24] };

/** Each department's subcategories' own rows, by department slug and subcategory slug. */
export const SUBCATEGORY_FIELDS: Record<string, Record<string, AttributeField[]>> = {
  electronics: {
    phones: [
      { ...storageGb, choices: ["64", "128", "256", "512", "1024"] },
      { ...ram, choices: ["4", "6", "8", "12", "16"] },
      { ...screen, ranges: [6, 6.5, 6.8] },
      network,
      colour,
      { ...batteryCapacity, ranges: [4000, 5000, 6000] },
      amount("maincamera", "Main camera", "الكاميرا الأساسية", "MP", { ranges: [48, 64, 108, 200] }),
      { ...refreshRate, choices: ["60", "90", "120", "144"] },
      { ...os, choices: ["iOS", "Android"], choicesAr: ["iOS", "أندرويد"] },
      { ...processor, choices: ["Apple", "Snapdragon", "MediaTek", "Exynos", "Google Tensor"], choicesAr: ["آبل", "سنابدراجون", "ميدياتك", "إكسينوس", "جوجل تنسور"] },
      pick("sim", "SIM", "الشريحة", [["Single SIM", "شريحة واحدة"], ["Dual SIM", "شريحتان"], ["eSIM", "eSIM"]]),
      waterResistant,
    ],
    tablets: [
      { ...storageGb, choices: ["64", "128", "256", "512", "1024"] },
      { ...ram, choices: ["4", "6", "8", "12", "16"] },
      { ...screen, ranges: [9, 10, 11, 12] },
      pick("cellular", "Connection", "الاتصال", [["Wi-Fi only", "واي فاي فقط"], ["Wi-Fi + Cellular", "واي فاي وشبكة خلوية"]]),
      { ...os, choices: ["iPadOS", "Android", "Windows"], choicesAr: ["iPadOS", "أندرويد", "ويندوز"] },
      colour,
      { ...batteryCapacity, ranges: [5000, 8000, 10000] },
      { ...refreshRate, choices: ["60", "90", "120", "144"] },
      { ...processor, choices: ["Apple", "Snapdragon", "MediaTek", "Exynos"], choicesAr: ["آبل", "سنابدراجون", "ميدياتك", "إكسينوس"] },
      yes("stylus", "Works with a stylus", "يدعم القلم"),
    ],
    computers: [
      kind("computertype", [["Gaming laptop", "لابتوب ألعاب"], ["Laptop", "لابتوب"], ["2-in-1", "جهاز 2 في 1"], ["All-in-one", "كمبيوتر متكامل"], ["Desktop", "كمبيوتر مكتبي"], ["Monitor", "شاشة"], ["Keyboard", "لوحة مفاتيح"], ["Mouse", "ماوس"], ["Printer", "طابعة"]]),
      { ...processor, choices: ["Intel Core i3", "Intel Core i5", "Intel Core i7", "Intel Core i9", "Intel Core Ultra", "AMD Ryzen 5", "AMD Ryzen 7", "AMD Ryzen 9", "Apple M series"] },
      { ...ram, choices: ["8", "16", "24", "32", "64"] },
      { ...storageGb, choices: ["256", "512", "1024", "2048"] },
      { ...screen, ranges: [14, 15, 16, 18, 24, 27] },
      offer("graphics", "Graphics", "كرت الشاشة", [["NVIDIA GeForce RTX", "NVIDIA GeForce RTX"], ["NVIDIA GeForce GTX", "NVIDIA GeForce GTX"], ["AMD Radeon", "AMD Radeon"], ["Integrated", "مدمج"]], { aliases: ["GPU"] }),
      { ...os, choices: ["Windows", "macOS", "ChromeOS", "No system"], choicesAr: ["ويندوز", "macOS", "ChromeOS", "بدون نظام"] },
      { ...refreshRate, choices: ["60", "120", "144", "165", "240"] },
      resolution,
      yes("touchscreen", "Touchscreen", "شاشة لمس"),
      colour,
    ],
    audio: [
      kind("audiotype", [["Earbuds", "سماعات أذن صغيرة"], ["Over-ear headphones", "سماعات فوق الأذن"], ["Neckband", "سماعات رقبة"], ["Soundbar", "ساوند بار"], ["Microphone", "ميكروفون"], ["Portable speaker", "مكبر صوت محمول"], ["Speaker", "مكبر صوت"], ["Headset", "سماعة رأس بميكروفون"]]),
      connection,
      yes("anc", "Noise cancelling", "عزل الضوضاء"),
      batteryLife,
      waterResistant,
      yes("mic", "Microphone", "ميكروفون مدمج"),
      workswith,
      { ...powerW, key: "outputpower", label: "Output power", labelAr: "قوة الصوت", ranges: [20, 50, 100, 300] },
      colour,
    ],
    wearables: [
      kind("wearabletype", [["Kids' watch", "ساعة أطفال"], ["Smartwatch", "ساعة ذكية"], ["Fitness band", "سوار رياضي"], ["Smart ring", "خاتم ذكي"], ["Strap", "سوار بديل"]]),
      workswith,
      amount("casesize", "Case size", "حجم الساعة", "mm", { ranges: [40, 42, 45, 47], aliases: ["Case"] }),
      { ...screen, ranges: [1.4, 1.8, 2] },
      pick("batterydays", "Battery life", "عمر البطارية", [["Up to 1 day", "حتى يوم"], ["2–4 days", "2–4 أيام"], ["5–7 days", "5–7 أيام"], ["Over 7 days", "أكثر من 7 أيام"]]),
      yes("gps", "GPS", "نظام تحديد المواقع GPS"),
      yes("heartrate", "Heart rate", "قياس نبض القلب"),
      yes("calls", "Calls from the wrist", "المكالمات من الساعة"),
      waterResistant,
      offer("strap", "Strap", "السوار", [["Silicone", "سيليكون"], ["Leather", "جلد"], ["Metal", "معدن"], ["Fabric", "قماش"]]),
      colour,
    ],
    tv: [
      kind("tvtype", [["Projector", "بروجكتر"], ["Streaming device", "جهاز بث"], ["TV mount", "حامل تلفزيون"], ["TV", "تلفزيون"]]),
      { ...screen, step: 1, ranges: [32, 43, 50, 55, 65, 75] },
      resolution,
      pick("panel", "Screen type", "نوع الشاشة", [["OLED", "OLED"], ["QLED", "QLED"], ["Mini LED", "Mini LED"], ["LED", "LED"]], { single: true }),
      yes("smarttv", "Smart TV", "تلفاز ذكي"),
      { ...os, choices: ["Google TV", "Android TV", "webOS", "Tizen", "Fire TV", "Roku"] },
      { ...refreshRate, choices: ["60", "100", "120", "144"] },
      yes("hdr", "HDR", "تقنية HDR"),
      { key: "hdmi", label: "HDMI ports", labelAr: "منافذ HDMI", choices: ["1", "2", "3", "4"] },
    ],
    cameras: [
      kind("cameratype", [["Drone", "درون"], ["Action", "رياضية"], ["Instant", "فورية"], ["Mirrorless", "بدون مرآة"], ["DSLR", "DSLR"], ["Compact", "مدمجة"], ["Doorbell", "جرس باب"], ["Recorder", "جهاز تسجيل"], ["Security", "مراقبة"], ["Lens", "عدسة"], ["Mount and tripod", "حامل"]]),
      pick("camerashape", "Security camera shape", "شكل كاميرا المراقبة", [["Dome", "قبة"], ["Bullet", "أسطوانية"], ["Turret", "برجية"], ["Pan and tilt", "متحركة"], ["Indoor cube", "مكعبة داخلية"]]),
      amount("megapixels", "Megapixels", "الميغابكسل", "MP", { ranges: [4, 5, 8, 12, 24] }),
      resolution,
      amount("lens", "Lens", "العدسة", "mm", { choices: ["2.8", "3.6", "4", "6"] }),
      pick("place", "Use", "مكان الاستخدام", [["Indoor", "داخلي"], ["Outdoor", "خارجي"], ["Indoor and outdoor", "داخلي وخارجي"]]),
      pick("cameralink", "Connection", "الاتصال", [["Wi-Fi", "واي فاي"], ["PoE", "PoE"], ["Wired", "سلكي"], ["4G SIM", "شريحة 4G"]]),
      yes("nightvision", "Night vision", "رؤية ليلية"),
      { key: "channels", label: "Channels", labelAr: "عدد القنوات", choices: ["4", "8", "16", "32"] },
      pick("camerapower", "Power source", "مصدر الطاقة", [["Battery", "بطارية"], ["Mains", "كهرباء"], ["Solar", "طاقة شمسية"]]),
      colour,
    ],
    gaming: [
      kind("gamingtype", [["Controller", "يد تحكم"], ["Gaming headset", "سماعة ألعاب"], ["Gaming chair", "كرسي ألعاب"], ["Gift card", "بطاقة رقمية"], ["Console", "جهاز ألعاب"], ["Game", "لعبة"], ["Accessory", "إكسسوار"]]),
      pick("platform", "Platform", "المنصة", [["PlayStation", "بلايستيشن"], ["Xbox", "إكس بوكس"], ["Nintendo Switch", "نينتندو سويتش"], ["PC", "الحاسوب"], ["Mobile", "الجوال"]]),
      { ...storageGb, choices: ["256", "512", "1024", "2048"] },
      pick("edition", "Edition", "الإصدار", [["Disc", "بقرص"], ["Digital", "رقمي"], ["Slim", "سليم"], ["Pro", "برو"]]),
      pick("genre", "Game type", "نوع اللعبة", [["Action", "أكشن"], ["Sports", "رياضة"], ["Racing", "سباق"], ["Adventure", "مغامرات"], ["Shooter", "تصويب"], ["Family", "عائلية"]]),
      connection,
      colour,
    ],
    accessories: [
      kind("accessorytype", [["Power bank", "باور بانك"], ["Screen protector", "واقي شاشة"], ["Charger", "شاحن"], ["Case and cover", "كفر وغطاء"], ["Memory and storage", "ذاكرة وتخزين"], ["Holder and stand", "حامل"], ["Hub and adapter", "موزع ومحول"], ["Smart home", "منزل ذكي"], ["Cable", "كيبل"], ["Battery", "بطارية"]]),
      offer("compatible", "Compatible with", "متوافق مع", [["iPhone", "آيفون"], ["Samsung", "سامسونج"], ["iPad", "آيباد"], ["MacBook", "ماك بوك"], ["Apple Watch", "ساعة آبل"], ["Universal", "جميع الأجهزة"]]),
      pick("connector", "Connector", "المنفذ", [["USB-C", "USB-C"], ["Lightning", "Lightning"], ["Micro-USB", "Micro-USB"], ["USB-A", "USB-A"], ["HDMI", "HDMI"], ["Wireless", "لاسلكي"]]),
      amount("chargingpower", "Charging power", "قوة الشحن", "W", { ranges: [20, 30, 65, 100] }),
      { ...batteryCapacity, ranges: [10000, 20000, 30000] },
      amount("length", "Length", "الطول", "m", { step: 0.1, ranges: [1, 2, 3, 10] }),
      { ...storageGb, choices: ["64", "128", "256", "512", "1024"] },
      connection,
      colour,
    ],
  },
  "home-and-kitchen": {
    "kitchen-appliances": [
      kind("appliancetype", [["Air fryer", "قلاية هوائية"], ["Coffee machine", "ماكينة قهوة"], ["Coffee grinder", "مطحنة قهوة"], ["Food processor", "محضرة طعام"], ["Stand mixer", "عجانة"], ["Hand blender", "خلاط يدوي"], ["Blender", "خلاط"], ["Mixer", "خفاقة"], ["Juicer", "عصارة"], ["Kettle", "غلاية"], ["Microwave", "ميكروويف"], ["Toaster", "محمصة"], ["Rice cooker", "طباخة أرز"], ["Grill", "شواية"], ["Oven", "فرن"], ["Hob", "طباخ"]]),
      { ...capacityL, ranges: [1.5, 3, 5, 8, 20] },
      { ...powerW, ranges: [500, 1000, 1500, 2000] },
      material(["Stainless steel", "ستانلس ستيل"], ["Glass", "زجاج"], ["Plastic", "بلاستيك"], ["Aluminium", "ألمنيوم"]),
      pick("controls", "Controls", "طريقة التحكم", [["Touch", "لمس"], ["Buttons", "أزرار"], ["Dial", "مفتاح دوّار"]]),
      dishwasher,
      cordless,
      colour,
    ],
    cookware: [
      kind("cookwaretype", [["Cookware set", "طقم طبخ"], ["Pressure cooker", "قدر ضغط"], ["Pan", "مقلاة"], ["Pot", "قدر"], ["Bakeware", "صواني الخبز"], ["Knife", "سكين"], ["Dinner set", "طقم سفرة"], ["Tea and coffee set", "طقم شاي وقهوة"], ["Cutlery", "ملاعق وشوك"], ["Cup and mug", "أكواب"], ["Plate and bowl", "صحون"], ["Flask", "دلة وترمس"], ["Food container", "علب حفظ الطعام"], ["Kitchen tools", "أدوات مطبخ"]]),
      material(["Stainless steel", "ستانلس ستيل"], ["Non-stick", "غير لاصق"], ["Cast iron", "حديد زهر"], ["Aluminium", "ألمنيوم"], ["Granite", "جرانيت"], ["Ceramic", "سيراميك"], ["Porcelain", "بورسلان"], ["Glass", "زجاج"], ["Wood", "خشب"], ["Silicone", "سيليكون"]),
      { ...pieces, ranges: [2, 6, 12, 24] },
      amount("diameter", "Diameter", "القطر", "cm", { ranges: [20, 24, 28, 32] }),
      { ...capacityL, ranges: [1, 3, 5, 10] },
      pick("hob", "Hob", "نوع الموقد", [["Gas", "غاز"], ["Electric", "كهربائي"], ["Induction", "حثّي"], ["All hobs", "جميع المواقد"]]),
      dishwasher,
      yes("ovensafe", "Oven safe", "آمن في الفرن"),
      colour,
    ],
    furniture: [
      kind("furnituretype", [["TV unit", "طاولة تلفزيون"], ["Sofa bed", "كنبة سرير"], ["Sofa", "كنبة"], ["Mattress", "مرتبة"], ["Bed", "سرير"], ["Desk", "مكتب"], ["Chair", "كرسي"], ["Coffee table", "طاولة قهوة"], ["Dining table", "طاولة طعام"], ["Table", "طاولة"], ["Wardrobe", "خزانة ملابس"], ["Drawers and cabinet", "أدراج وخزائن"], ["Shelf and bookcase", "أرفف ومكتبة"], ["Stool and pouf", "بوف ومقعد"]]),
      material(["Wood", "خشب"], ["MDF", "خشب MDF"], ["Metal", "معدن"], ["Fabric", "قماش"], ["Velvet", "مخمل"], ["Leather", "جلد"], ["Glass", "زجاج"], ["Marble", "رخام"], ["Rattan", "راتان"]),
      bedSize,
      room,
      { key: "seats", label: "Seats", labelAr: "عدد المقاعد", choices: ["1", "2", "3", "4", "6", "8"] },
      styleOf,
      amount("width", "Width", "العرض", "cm", { ranges: [60, 120, 160, 200] }),
      yes("withstorage", "With storage", "مع تخزين"),
      pick("assembly", "Assembly", "التركيب", [["Assembled", "مركّب"], ["Needs assembly", "يحتاج إلى تركيب"]]),
      colour,
    ],
    decor: [
      kind("decortype", [["Ceiling light", "ثريا وإضاءة سقف"], ["Floor lamp", "مصباح أرضي"], ["Table lamp", "مصباح طاولة"], ["Wall light", "إضاءة جدار"], ["String light", "حبل إضاءة"], ["Lamp", "مصباح"], ["Mirror", "مرآة"], ["Rug", "سجادة"], ["Curtain", "ستارة"], ["Vase", "مزهرية"], ["Candle", "شمعة"], ["Clock", "ساعة حائط"], ["Frame and wall art", "براويز ولوحات"], ["Plant and planter", "نباتات وأصص"], ["Incense burner", "مبخرة"]]),
      material(["Wood", "خشب"], ["Metal", "معدن"], ["Brass", "نحاس"], ["Glass", "زجاج"], ["Ceramic", "سيراميك"], ["Fabric", "قماش"], ["Cotton", "قطن"], ["Wool", "صوف"], ["Marble", "رخام"]),
      room,
      styleOf,
      pick("shape", "Shape", "الشكل", [["Round", "دائري"], ["Square", "مربع"], ["Rectangular", "مستطيل"], ["Oval", "بيضاوي"], ["Irregular", "حر"]]),
      pick("light", "Light colour", "لون الإضاءة", [["Warm white", "أبيض دافئ"], ["Cool white", "أبيض بارد"], ["Daylight", "ضوء النهار"], ["Colour", "ملوّن"]]),
      pick("lamppower", "Power source", "مصدر الطاقة", [["Mains", "كهرباء"], ["Battery", "بطارية"], ["Rechargeable", "قابل للشحن"], ["Solar", "طاقة شمسية"]]),
      homeScent,
      colour,
    ],
    bedding: [
      kind("beddingtype", [["Duvet cover", "غطاء لحاف"], ["Mattress protector", "واقي مرتبة"], ["Pillowcase", "كيس مخدة"], ["Bed sheet", "شرشف"], ["Duvet", "لحاف"], ["Blanket", "بطانية"], ["Pillow", "مخدة"], ["Towel", "منشفة"], ["Bathrobe", "روب حمام"], ["Bath mat", "دواسة حمام"], ["Shower curtain", "ستارة حمام"]]),
      bedSize,
      material(["Cotton", "قطن"], ["Microfibre", "مايكروفايبر"], ["Linen", "كتان"], ["Bamboo", "بامبو"], ["Silk", "حرير"], ["Polyester", "بوليستر"]),
      { key: "threadcount", label: "Thread count", labelAr: "عدد الخيوط", ranges: [200, 300, 400, 600] },
      { ...pieces, ranges: [2, 4, 6, 10] },
      pattern,
      season,
      colour,
    ],
    "home-appliances": [
      kind("hometype", [["Robot vacuum", "مكنسة روبوت"], ["Vacuum cleaner", "مكنسة كهربائية"], ["Garment steamer", "مكواة بخار"], ["Iron", "مكواة"], ["Washer dryer", "غسالة ونشافة"], ["Washing machine", "غسالة"], ["Dryer", "نشافة"], ["Dishwasher", "غسالة صحون"], ["Fridge", "ثلاجة"], ["Freezer", "فريزر"], ["Water dispenser", "براد ماء"], ["Air conditioner", "مكيف"], ["Air purifier", "منقي هواء"], ["Humidifier", "مرطب هواء"], ["Heater", "دفاية"], ["Fan", "مروحة"]]),
      { ...capacityL, ranges: [1, 3, 10, 200, 400] },
      amount("load", "Load", "حمولة الغسيل", "kg", { step: 0.1, ranges: [7, 9, 12] }),
      { ...powerW, ranges: [500, 1000, 2000, 2400] },
      cordless,
      yes("inverter", "Inverter motor", "محرك إنفرتر"),
      yes("smart", "Phone control", "تحكم من الجوال"),
      colour,
    ],
    cleaning: [
      kind("cleaningtype", [["Mop and bucket", "ممسحة ودلو"], ["Broom and brush", "مكنسة وفرشاة"], ["Laundry detergent", "منظف غسيل"], ["Fabric softener", "منعم ملابس"], ["Dishwashing", "منظف صحون"], ["Air freshener", "معطر جو"], ["Cleaner", "منظف"], ["Laundry basket", "سلة غسيل"], ["Bin", "سلة مهملات"], ["Storage box", "صندوق تخزين"], ["Organiser", "منظم"], ["Cloth and sponge", "فوط وإسفنج"]]),
      pick("cleanerform", "Form", "الشكل", [["Liquid", "سائل"], ["Powder", "بودرة"], ["Spray", "بخاخ"], ["Pods", "كبسولات"], ["Wipes", "مناديل"]]),
      homeScent,
      { ...capacityL, ranges: [1, 3, 5, 20] },
      { ...pieces, ranges: [2, 6, 12] },
      material(["Plastic", "بلاستيك"], ["Fabric", "قماش"], ["Metal", "معدن"], ["Wood", "خشب"], ["Microfibre", "مايكروفايبر"]),
      room,
      colour,
    ],
  },
  beauty: {
    skincare: [
      kind("skinproduct", [["Sunscreen", "واقي شمس"], ["Cleanser", "غسول"], ["Toner", "تونر"], ["Serum", "سيروم"], ["Eye care", "عناية بالعيون"], ["Lip care", "عناية بالشفاه"], ["Face mask", "قناع وجه"], ["Scrub", "مقشر"], ["Moisturiser", "مرطب"], ["Cream", "كريم"], ["Face oil", "زيت للوجه"], ["Skincare set", "طقم عناية"], ["Skincare tools", "أدوات عناية"]]),
      skinType,
      pick("concern", "Concern", "المشكلة", [["Dryness", "الجفاف"], ["Oiliness", "الدهون"], ["Acne", "حب الشباب"], ["Ageing", "علامات التقدم في السن"], ["Dark spots", "البقع الداكنة"], ["Dullness", "البهتان"], ["Sensitivity", "الحساسية"], ["Blackheads", "الرؤوس السوداء"]]),
      ingredient(["Hyaluronic acid", "حمض الهيالورونيك"], ["Vitamin C", "فيتامين C"], ["Retinol", "ريتينول"], ["Niacinamide", "نياسيناميد"], ["Salicylic acid", "حمض الساليسيليك"], ["Collagen", "كولاجين"], ["Aloe vera", "ألوفيرا"], ["Argan oil", "زيت الأرغان"], ["Coconut oil", "زيت جوز الهند"], ["Shea butter", "زبدة الشيا"]),
      { key: "spf", label: "SPF", labelAr: "عامل الحماية SPF", choices: ["15", "30", "50"] },
      pick("bodyarea", "Used on", "منطقة الاستخدام", [["Face", "الوجه"], ["Body", "الجسم"], ["Eyes", "العينان"], ["Lips", "الشفاه"], ["Hands", "اليدان"], ["Feet", "القدمان"]]),
      freeFrom,
      volumeMl(30, 50, 100, 200),
      forWhom,
    ],
    makeup: [
      kind("makeuptype", [["Lashes", "رموش"], ["Mascara", "ماسكارا"], ["Eyeliner", "آيلاينر وكحل"], ["Eyebrows", "حواجب"], ["Eyeshadow", "ظلال عيون"], ["Lip gloss", "ملمع شفاه"], ["Lip liner", "محدد شفاه"], ["Lipstick", "أحمر شفاه"], ["Concealer", "كونسيلر"], ["Foundation", "كريم أساس"], ["Primer", "برايمر"], ["Highlighter and bronzer", "هايلايتر وبرونزر"], ["Blush", "بلاشر"], ["Powder", "بودرة"], ["Nails", "أظافر"], ["Makeup remover", "مزيل مكياج"], ["Sponge", "إسفنجة مكياج"], ["Brush", "فرشاة مكياج"], ["Makeup set", "طقم مكياج"]]),
      { key: "shade", label: "Shade", labelAr: "الدرجة", colours: true, aliases: ["Colour", "Color", "اللون"] },
      pick("finish", "Finish", "اللمسة النهائية", [["Matte", "مطفي"], ["Satin", "ساتان"], ["Glossy", "لامع"], ["Shimmer", "براق"], ["Natural", "طبيعي"]]),
      pick("coverage", "Coverage", "التغطية", [["Light", "خفيفة"], ["Medium", "متوسطة"], ["Full", "كاملة"]]),
      formula,
      yes("waterproof", "Waterproof", "مقاوم للماء"),
      yes("longlasting", "Long lasting", "طويل الثبات"),
      skinType,
      freeFrom,
    ],
    haircare: [
      kind("hairproduct", [["Hair dryer", "مجفف شعر"], ["Straightener", "مكواة شعر"], ["Curler", "جهاز تجعيد"], ["Brush and comb", "فرشاة ومشط"], ["Shampoo", "شامبو"], ["Conditioner", "بلسم"], ["Hair colour", "صبغة شعر"], ["Hair mask", "ماسك شعر"], ["Serum", "سيروم"], ["Leave-in and spray", "بخاخ ومرطب بدون شطف"], ["Treatment", "علاج وبروتين"], ["Styling", "تصفيف"], ["Hair oil", "زيت شعر"], ["Hair cream", "كريم شعر"], ["Hair accessories", "إكسسوارات شعر"], ["Hair set", "طقم عناية بالشعر"]]),
      pick("hairtype", "Hair type", "نوع الشعر", [["Straight", "ناعم"], ["Wavy", "مموج"], ["Curly", "مجعد"], ["Dry", "جاف"], ["Oily", "دهني"], ["Damaged", "تالف"], ["Colour-treated", "مصبوغ"], ["All hair types", "جميع أنواع الشعر"]]),
      pick("hairconcern", "Concern", "المشكلة", [["Hair loss", "تساقط الشعر"], ["Dandruff", "القشرة"], ["Frizz", "الهيشان"], ["Dryness", "الجفاف"], ["Damage", "التلف"], ["Yellow tones", "الاصفرار"], ["Volume", "الكثافة"], ["Split ends", "تقصف الأطراف"]]),
      ingredient(["Keratin", "كيراتين"], ["Argan oil", "زيت الأرغان"], ["Coconut oil", "زيت جوز الهند"], ["Jojoba", "جوجوبا"], ["Macadamia", "مكاديميا"], ["Olive oil", "زيت الزيتون"], ["Castor oil", "زيت الخروع"], ["Rosemary", "إكليل الجبل"], ["Collagen", "كولاجين"], ["Biotin", "بيوتين"], ["Protein", "بروتين"], ["Garlic and onion", "ثوم وبصل"]),
      volumeMl(100, 250, 500, 1000),
      freeFrom,
      forWhom,
      yes("salon", "For salons", "للصالونات"),
    ],
    fragrance: [
      kind("scenttype", [["Gift set", "طقم هدايا"], ["Body mist", "بخاخ للجسم"], ["Hair mist", "معطر شعر"], ["Bakhoor and incense", "بخور"], ["Home fragrance", "معطر منزل"], ["Perfume oil", "دهن ومخلط"], ["Perfume", "عطر"]]),
      forWhom,
      pick("concentration", "Concentration", "التركيز", [["Eau de parfum", "أو دو بارفان"], ["Eau de toilette", "أو دو تواليت"], ["Eau de cologne", "أو دو كولونيا"], ["Parfum", "بارفان"], ["Oil", "دهن"], ["Bakhoor", "بخور"]]),
      pick("notes", "Scent family", "العائلة العطرية", [["Oud", "عود"], ["Musk", "مسك"], ["Amber", "عنبر"], ["Floral", "زهري"], ["Woody", "خشبي"], ["Citrus", "حمضي"], ["Fruity", "فاكهي"], ["Vanilla", "فانيليا"], ["Spicy", "توابل"], ["Leather", "جلد"]]),
      volumeMl(30, 50, 100, 150),
    ],
    "personal-care": [
      kind("caretype", [["Hair removal", "إزالة الشعر"], ["Shaving", "حلاقة"], ["Deodorant", "مزيل عرق"], ["Oral care", "عناية بالفم"], ["Body scrub", "مقشر للجسم"], ["Foot care", "عناية بالقدم"], ["Hand care", "عناية باليد"], ["Nail care", "عناية بالأظافر"], ["Tweezers and scissors", "ملاقط ومقصات"], ["Massage", "مساج"], ["Body lotion", "لوشن للجسم"], ["Body oil", "زيت للجسم"], ["Soap", "صابون"], ["Body wash", "غسول للجسم"], ["Brush", "فرشاة"], ["Set", "طقم"]]),
      forWhom,
      beautyScent,
      ingredient(["Coconut oil", "زيت جوز الهند"], ["Argan oil", "زيت الأرغان"], ["Olive oil", "زيت الزيتون"], ["Shea butter", "زبدة الشيا"], ["Aloe vera", "ألوفيرا"], ["Charcoal", "فحم"], ["Honey", "عسل"], ["Tea tree", "شجرة الشاي"]),
      skinType,
      freeFrom,
      volumeMl(100, 250, 500, 1000),
      pick("carepower", "Power source", "مصدر الطاقة", [["Manual", "يدوي"], ["Battery", "بطارية"], ["Rechargeable", "قابل للشحن"], ["Mains", "كهرباء"]]),
      { key: "colour", label: "Colour", labelAr: "اللون", colours: true, aliases: colour.aliases },
    ],
  },
  style: {
    women: [
      kind("womenstype", [["Abaya", "عباية"], ["Jalabiya and kaftan", "جلابية وقفطان"], ["Dress", "فستان"], ["Jumpsuit", "جمبسوت"], ["Skirt", "تنورة"], ["Blouse", "بلوزة"], ["T-shirt", "تيشيرت"], ["Shirt", "قميص"], ["Jeans", "جينز"], ["Trousers", "بنطلون"], ["Jacket and coat", "جاكيت ومعطف"], ["Knitwear", "ملابس صوفية"], ["Sleepwear", "ملابس نوم"], ["Lingerie", "ملابس داخلية"]]),
      clothesSize,
      colour,
      material(["Cotton", "قطن"], ["Linen", "كتان"], ["Silk", "حرير"], ["Satin", "ساتان"], ["Chiffon", "شيفون"], ["Crepe", "كريب"], ["Denim", "دنيم"], ["Wool", "صوف"], ["Viscose", "فيسكوز"], ["Polyester", "بوليستر"]),
      { key: "fit", label: "Fit", labelAr: "القَصّة", options: ["Regular", "Slim", "Relaxed", "Oversized"], optionsAr: ["عادية", "ضيقة", "مريحة", "واسعة"] },
      pick("sleeve", "Sleeves", "الأكمام", [["Sleeveless", "بدون أكمام"], ["Short", "قصيرة"], ["Three-quarter", "ثلاثة أرباع"], ["Long", "طويلة"]]),
      pick("garmentlength", "Length", "الطول", [["Mini", "قصير"], ["Knee length", "للركبة"], ["Midi", "ميدي"], ["Maxi", "طويل"]]),
      pick("neckline", "Neckline", "فتحة الرقبة", [["Round neck", "دائرية"], ["V-neck", "V"], ["Collared", "بياقة"], ["High neck", "عالية"], ["Off-shoulder", "أوف شولدر"]]),
      pattern,
      wearFor,
      season,
    ],
    men: [
      kind("menstype", [["Dishdasha and thobe", "دشداشة وثوب"], ["Ghutra and shemagh", "غترة وشماغ"], ["Polo shirt", "بولو"], ["T-shirt", "تيشيرت"], ["Shirt", "قميص"], ["Jeans", "جينز"], ["Shorts", "شورت"], ["Trousers", "بنطلون"], ["Suit", "بدلة"], ["Jacket and coat", "جاكيت ومعطف"], ["Hoodie and sweatshirt", "هودي وسويت شيرت"], ["Sleepwear", "ملابس نوم"], ["Underwear and socks", "ملابس داخلية وجوارب"]]),
      clothesSize,
      colour,
      material(["Cotton", "قطن"], ["Linen", "كتان"], ["Denim", "دنيم"], ["Wool", "صوف"], ["Polyester", "بوليستر"], ["Fleece", "فليس"], ["Leather", "جلد"]),
      { key: "fit", label: "Fit", labelAr: "القَصّة", options: ["Regular", "Slim", "Relaxed", "Oversized"], optionsAr: ["عادية", "ضيقة", "مريحة", "واسعة"] },
      pick("sleeve", "Sleeves", "الأكمام", [["Sleeveless", "بدون أكمام"], ["Short", "قصيرة"], ["Three-quarter", "ثلاثة أرباع"], ["Long", "طويلة"]]),
      pick("neckline", "Neckline", "فتحة الرقبة", [["Round neck", "دائرية"], ["V-neck", "V"], ["Collared", "بياقة"], ["High neck", "عالية"], ["Off-shoulder", "أوف شولدر"]]),
      pattern,
      wearFor,
      season,
    ],
    kids: [
      kind("kidstype", [["Dress", "فستان"], ["Set", "طقم"], ["T-shirt", "تيشيرت"], ["Shirt", "قميص"], ["Trousers", "بنطلون"], ["Shorts", "شورت"], ["Jacket", "جاكيت"], ["Sleepwear", "ملابس نوم"], ["School uniform", "زي مدرسي"], ["Traditional wear", "ملابس تراثية"], ["Shoes", "أحذية"]]),
      forWhom,
      childAge,
      size,
      colour,
      material(["Cotton", "قطن"], ["Linen", "كتان"], ["Denim", "دنيم"], ["Wool", "صوف"], ["Polyester", "بوليستر"]),
      pick("sleeve", "Sleeves", "الأكمام", [["Sleeveless", "بدون أكمام"], ["Short", "قصيرة"], ["Three-quarter", "ثلاثة أرباع"], ["Long", "طويلة"]]),
      pattern,
      season,
    ],
    shoes: [
      kind("shoetype", [["Trainers", "أحذية رياضية"], ["Slippers", "نعال"], ["Sandals", "صنادل"], ["Boots", "بوت"], ["Heels", "كعب عالٍ"], ["Loafers", "لوفر"], ["Flats", "أحذية مسطحة"], ["Formal shoes", "أحذية رسمية"]]),
      shoeSize,
      forWhom,
      colour,
      material(["Leather", "جلد"], ["Suede", "شامواه"], ["Faux leather", "جلد صناعي"], ["Canvas", "كانفاس"], ["Mesh", "شبك"], ["Rubber", "مطاط"]),
      pick("heel", "Heel", "الكعب", [["Flat", "مسطح"], ["Low", "منخفض"], ["Medium", "متوسط"], ["High", "عالٍ"]]),
      pick("closure", "Closure", "الإغلاق", [["Laces", "رباط"], ["Slip-on", "بدون رباط"], ["Buckle", "إبزيم"], ["Zip", "سحاب"], ["Velcro", "لاصق"], ["Magnet", "مغناطيس"]]),
      wearFor,
    ],
    bags: [
      kind("bagtype", [["Backpack", "حقيبة ظهر"], ["Crossbody", "كروس"], ["Tote", "توت"], ["Clutch", "كلاتش"], ["Laptop bag", "حقيبة لابتوب"], ["Travel bag", "حقيبة سفر"], ["Luggage", "شنطة سفر"], ["Wallet", "محفظة"], ["Card holder", "حافظة بطاقات"], ["Shoulder bag", "حقيبة كتف"], ["Handbag", "حقيبة يد"]]),
      colour,
      material(["Leather", "جلد"], ["Faux leather", "جلد صناعي"], ["Suede", "شامواه"], ["Canvas", "كانفاس"], ["Nylon", "نايلون"], ["Polycarbonate", "بولي كربونات"]),
      forWhom,
      pick("bagsize", "Bag size", "حجم الحقيبة", [["Mini", "ميني"], ["Small", "صغير"], ["Medium", "متوسط"], ["Large", "كبير"]]),
      pick("closure", "Closure", "الإغلاق", [["Laces", "رباط"], ["Slip-on", "بدون رباط"], ["Buckle", "إبزيم"], ["Zip", "سحاب"], ["Velcro", "لاصق"], ["Magnet", "مغناطيس"]]),
      pattern,
      wearFor,
    ],
    accessories: [
      kind("accessorytype", [["Necklace", "قلادة"], ["Bracelet", "سوار"], ["Earrings", "حلق"], ["Ring", "خاتم"], ["Jewellery set", "طقم مجوهرات"], ["Watch", "ساعة"], ["Sunglasses", "نظارة شمسية"], ["Belt", "حزام"], ["Scarf and shawl", "شال ووشاح"], ["Hat and cap", "قبعة"], ["Hair accessories", "إكسسوارات شعر"], ["Keychain", "ميدالية"], ["Prayer beads", "مسباح"]]),
      pick("metal", "Metal", "المعدن", [["Gold", "ذهب"], ["Gold plated", "مطلي بالذهب"], ["Rose gold", "ذهب وردي"], ["Sterling silver", "فضة إسترليني"], ["Silver plated", "مطلي بالفضة"], ["Stainless steel", "ستانلس ستيل"]]),
      pick("stone", "Stone", "الحجر", [["Pearl", "لؤلؤ"], ["Zirconia", "زركون"], ["Crystal", "كريستال"], ["Diamond", "ألماس"], ["Turquoise", "فيروز"], ["Natural stone", "حجر طبيعي"]]),
      colour,
      material(["Leather", "جلد"], ["Cotton", "قطن"], ["Silk", "حرير"], ["Wool", "صوف"], ["Metal", "معدن"], ["Acetate", "أسيتات"]),
      forWhom,
      size,
      wearFor,
    ],
    sportswear: [
      kind("sportstype", [["Swimwear", "ملابس سباحة"], ["Tracksuit", "بدلة رياضية"], ["Leggings", "ليقنز"], ["Sports bra", "حمالة رياضية"], ["Jersey", "قميص فريق"], ["Shorts", "شورت"], ["Hoodie and jacket", "هودي وجاكيت"], ["Trousers", "بنطلون رياضي"], ["T-shirt and top", "تيشيرت وتوب"], ["Socks", "جوارب"]]),
      clothesSize,
      colour,
      forWhom,
      pick("sport", "Sport", "الرياضة", [["Running", "جري"], ["Gym and training", "جيم وتدريب"], ["Yoga", "يوغا"], ["Football", "كرة القدم"], ["Swimming", "سباحة"], ["Padel and tennis", "بادل وتنس"], ["Cycling", "دراجات"]]),
      material(["Polyester", "بوليستر"], ["Cotton", "قطن"], ["Nylon", "نايلون"], ["Elastane", "إيلاستين"], ["Fleece", "فليس"]),
      { key: "fit", label: "Fit", labelAr: "القَصّة", options: ["Regular", "Slim", "Relaxed", "Oversized"], optionsAr: ["عادية", "ضيقة", "مريحة", "واسعة"] },
      pick("sleeve", "Sleeves", "الأكمام", [["Sleeveless", "بدون أكمام"], ["Short", "قصيرة"], ["Three-quarter", "ثلاثة أرباع"], ["Long", "طويلة"]]),
      season,
    ],
  },
  grocery: {
    fresh: [kind("freshtype", [["Fruit", "فواكه"], ["Vegetables", "خضروات"], ["Herbs", "أعشاب"], ["Salad", "سلطات"]]), origin, foodWeight, organic, keptHow, packSize],
    pantry: [
      kind("pantrytype", [["Rice", "أرز"], ["Pasta", "معكرونة"], ["Flour and baking", "طحين وخبز"], ["Olive oil", "زيت زيتون"], ["Oil and ghee", "زيوت وسمن"], ["Spices", "بهارات"], ["Sauces", "صلصات"], ["Pulses", "بقوليات"], ["Sugar and honey", "سكر وعسل"], ["Canned food", "معلبات"], ["Breakfast cereal", "حبوب إفطار"]]),
      foodWeight, origin, diet, organic, packSize,
    ],
    dairy: [
      kind("dairytype", [["Laban", "لبن"], ["Yoghurt", "زبادي"], ["Cheese", "جبن"], ["Butter", "زبدة"], ["Cream", "قشطة وكريمة"], ["Eggs", "بيض"], ["Milk", "حليب"]]),
      keptHow, diet, foodWeight, origin, organic, packSize,
    ],
    bakery: [kind("bakerytype", [["Bread", "خبز"], ["Croissant and pastry", "كرواسون ومعجنات"], ["Cake", "كيك"], ["Buns", "صمون"]]), keptHow, diet, foodWeight, origin],
    snacks: [
      kind("snacktype", [["Dates", "تمور"], ["Chocolate", "شوكولاتة"], ["Chips", "شيبس"], ["Biscuits", "بسكويت"], ["Nuts", "مكسرات"], ["Sweets", "حلويات"]]),
      foodWeight, diet, origin, packSize,
    ],
    beverages: [
      kind("drinktype", [["Water", "ماء"], ["Juice", "عصير"], ["Coffee", "قهوة"], ["Tea", "شاي"], ["Soft drink", "مشروب غازي"], ["Energy drink", "مشروب طاقة"]]),
      diet, origin, packSize, organic,
    ],
    meat: [kind("meattype", [["Chicken", "دجاج"], ["Beef", "لحم بقري"], ["Lamb", "لحم غنم"], ["Fish", "سمك"], ["Shrimp", "روبيان"]]), keptHow, foodWeight, origin],
  },
  "health-and-wellness": {
    vitamins: [
      kind("supplement", [["Multivitamin", "متعدد الفيتامينات"], ["Vitamin C", "فيتامين C"], ["Vitamin D", "فيتامين D"], ["Vitamin B", "فيتامين B"], ["Omega 3", "أوميغا 3"], ["Collagen", "كولاجين"], ["Biotin", "بيوتين"], ["Iron", "حديد"], ["Zinc", "زنك"], ["Magnesium", "مغنيسيوم"], ["Calcium", "كالسيوم"], ["Probiotics", "بروبيوتيك"]]),
      form,
      pick("goal", "Health goal", "الهدف الصحي", [["Immunity", "المناعة"], ["Energy", "الطاقة"], ["Hair and nails", "الشعر والأظافر"], ["Bones and joints", "العظام والمفاصل"], ["Sleep", "النوم"], ["Digestion", "الهضم"], ["Heart", "القلب"]]),
      healthFor,
      { ...count, ranges: [30, 60, 90, 120] },
      flavour(["Orange", "برتقال"], ["Strawberry", "فراولة"], ["Lemon", "ليمون"], ["Berry", "توت"], ["Unflavoured", "بدون نكهة"]),
      healthDiet,
    ],
    "sports-nutrition": [
      kind("nutritiontype", [["Mass gainer", "جينر"], ["Whey isolate", "بروتين آيزوليت"], ["Protein bar", "بروتين بار"], ["Whey protein", "واي بروتين"], ["Creatine", "كرياتين"], ["BCAA and amino acids", "أحماض أمينية"], ["Pre-workout", "بري ورك آوت"], ["Fat burner", "حارق دهون"], ["Electrolytes", "إلكتروليت"]]),
      flavour(["Chocolate", "شوكولاتة"], ["Vanilla", "فانيليا"], ["Strawberry", "فراولة"], ["Cookies and cream", "كوكيز آند كريم"], ["Caramel", "كراميل"], ["Unflavoured", "بدون نكهة"]),
      form,
      amount("netweight", "Net weight", "الوزن الصافي", "g", { ranges: [500, 1000, 2000, 4000] }),
      { key: "servings", label: "Servings", labelAr: "عدد الحصص", ranges: [20, 30, 60] },
      healthDiet,
    ],
    "medical-devices": [
      kind("devicetype", [["Blood pressure monitor", "جهاز ضغط"], ["Thermometer", "ميزان حرارة"], ["Glucose monitor", "جهاز سكر"], ["Pulse oximeter", "جهاز أكسجين"], ["Nebuliser", "جهاز بخار"], ["Stethoscope", "سماعة طبية"], ["Scales", "ميزان"], ["Wheelchair", "كرسي متحرك"], ["Support and brace", "دعامات ومشدات"]]),
      pick("measures", "Measured on", "مكان القياس", [["Arm", "الذراع"], ["Wrist", "المعصم"], ["Finger", "الإصبع"], ["Forehead", "الجبين"], ["Ear", "الأذن"]]),
      powerSource,
      yes("digital", "Digital display", "شاشة رقمية"),
      yes("bluetooth", "Phone app", "تطبيق على الجوال"),
      healthFor,
    ],
    "first-aid": [
      kind("aidtype", [["First aid kit", "حقيبة إسعافات"], ["Plasters", "لزقات"], ["Bandage", "ضماد"], ["Gauze", "شاش"], ["Antiseptic", "مطهر"], ["Sanitiser", "معقم"], ["Masks and gloves", "كمامات وقفازات"], ["Hot and cold pack", "كمادات"]]),
      { ...count, ranges: [10, 20, 50, 100] },
      yes("waterproof", "Waterproof", "مقاوم للماء"),
      healthFor,
    ],
    "eye-care": [
      kind("eyetype", [["Contact lenses", "عدسات لاصقة"], ["Lens solution", "محلول عدسات"], ["Eye drops", "قطرة عين"], ["Reading glasses", "نظارة قراءة"]]),
      pick("wear", "Wearing time", "مدة الاستخدام", [["Daily", "يومية"], ["Monthly", "شهرية"], ["Yearly", "سنوية"]]),
      colour,
      { ...count, ranges: [2, 10, 30] },
      amount("volume", "Volume", "الحجم", "ml", { ranges: [15, 100, 300] }),
      powerSource,
    ],
    wellness: [
      kind("wellnesstype", [["Massage gun", "مسدس مساج"], ["Massager", "جهاز مساج"], ["Essential oil", "زيت عطري"], ["Diffuser", "فواحة"], ["Herbal tea", "شاي أعشاب"], ["Sleep aid", "مساعد على النوم"], ["Heating pad", "وسادة تدفئة"]]),
      pick("bodyarea", "Used on", "منطقة الاستخدام", [["Neck and shoulders", "الرقبة والأكتاف"], ["Back", "الظهر"], ["Feet", "القدمان"], ["Eyes", "العينان"], ["Full body", "كامل الجسم"]]),
      powerSource,
      offer("scent", "Scent", "الرائحة", [["Lavender", "لافندر"], ["Eucalyptus", "كينا"], ["Mint", "نعناع"], ["Lemon", "ليمون"], ["Rose", "ورد"]]),
      colour,
    ],
  },
  baby: {
    diapers: [
      kind("diapertype", [["Diaper pants", "حفاض كيلوت"], ["Swim diapers", "حفاضات سباحة"], ["Wipes", "مناديل مبللة"], ["Changing mat", "فرشة تغيير"], ["Diapers", "حفاضات"]]),
      babySize("1", "2", "3", "4", "5", "6", "7"),
      { ...babyCount, ranges: [30, 60, 100, 150] },
      { key: "babyweight", label: "Baby's weight", labelAr: "وزن الطفل", unit: "kg", ranges: [5, 8, 12, 16] },
      babyAge,
      pick("freefrom", "Free from", "خالٍ من", [["Fragrance", "العطور"], ["Parabens", "البارابين"], ["Alcohol", "الكحول"]]),
    ],
    feeding: [
      kind("feedingtype", [["Breast pump", "شفاط حليب"], ["Bottle steriliser", "معقم رضاعات"], ["Bottle warmer", "مدفئ رضاعات"], ["Formula milk", "حليب أطفال"], ["Feeding bottle", "رضاعة"], ["Pacifier", "لهاية"], ["Teether", "عضاضة"], ["Training cup", "كوب تدريب"], ["Bib", "مريلة"], ["Plate and spoon", "صحون وملاعق"], ["High chair", "كرسي طعام"]]),
      babyAge,
      material(["Silicone", "سيليكون"], ["Glass", "زجاج"], ["Plastic", "بلاستيك"], ["Stainless steel", "ستانلس ستيل"]),
      amount("volume", "Volume", "الحجم", "ml", { ranges: [150, 240, 330] }),
      yes("bpafree", "BPA free", "خالٍ من BPA"),
      yes("anticolic", "Anti-colic", "مضاد للمغص"),
      colour,
    ],
    strollers: [
      kind("strollertype", [["Travel system", "نظام سفر متكامل"], ["Double stroller", "عربة لطفلين"], ["Car seat", "كرسي سيارة"], ["Baby carrier", "حمالة أطفال"], ["Walker", "مشاية"], ["Stroller", "عربة أطفال"]]),
      babyAge,
      amount("weightlimit", "Up to", "حتى وزن", "kg", { ranges: [10, 15, 20, 30] }),
      foldable,
      yes("isofix", "ISOFIX", "نظام ISOFIX"),
      yes("reclines", "Lies flat", "يستلقي بالكامل"),
      colour,
    ],
    nursery: [
      kind("nurserytype", [["Baby monitor", "جهاز مراقبة"], ["Playpen", "حظيرة أطفال"], ["Baby swing", "أرجوحة أطفال"], ["Changing table", "طاولة تغيير"], ["Crib and cot", "سرير أطفال"], ["Bedding", "مفروشات"], ["Night light", "إضاءة ليلية"], ["Storage", "تخزين"]]),
      babyAge,
      material(["Wood", "خشب"], ["Cotton", "قطن"], ["Metal", "معدن"], ["Plastic", "بلاستيك"], ["Fabric", "قماش"]),
      foldable,
      colour,
    ],
    "bath-and-care": [
      kind("babycaretype", [["Baby shampoo", "شامبو أطفال"], ["Baby lotion", "لوشن أطفال"], ["Baby oil", "زيت أطفال"], ["Rash cream", "كريم تسلخات"], ["Baby powder", "بودرة أطفال"], ["Bath tub", "حوض استحمام"], ["Baby soap", "صابون أطفال"], ["Towel", "منشفة"], ["Grooming kit", "طقم عناية"]]),
      babyAge,
      amount("volume", "Volume", "الحجم", "ml", { ranges: [100, 200, 500] }),
      pick("freefrom", "Free from", "خالٍ من", [["Fragrance", "العطور"], ["Parabens", "البارابين"], ["Alcohol", "الكحول"]]),
      pick("babyskin", "Skin type", "نوع البشرة", [["Sensitive", "حساسة"], ["Dry", "جافة"], ["Normal", "عادية"]]),
    ],
    "baby-clothing": [
      kind("babyweartype", [["Bodysuit", "بدي"], ["Romper", "سالوبيت"], ["Sleepsuit", "ملابس نوم"], ["Swaddle", "قماط"], ["Clothing set", "طقم ملابس"], ["Hat and mittens", "قبعة وقفازات"], ["Socks and shoes", "جوارب وأحذية"]]),
      babyAge,
      { ...size },
      forWhom,
      colour,
      material(["Cotton", "قطن"], ["Muslin", "موسلين"], ["Bamboo", "بامبو"], ["Wool", "صوف"], ["Fleece", "فليس"]),
      { ...babyCount, ranges: [2, 4, 6] },
      season,
    ],
  },
  "toys-and-games": {
    dolls: [
      kind("dolltype", [["Doll house", "بيت دمى"], ["Action figure", "مجسم شخصية"], ["Plush toy", "دمية محشوة"], ["Doll", "دمية"]]),
      childAge, forWhom, character,
      amount("height", "Height", "الارتفاع", "cm", { ranges: [15, 30, 50] }),
      toyMaterial, colour,
    ],
    building: [
      kind("buildtype", [["Magnetic tiles", "مكعبات مغناطيسية"], ["Building bricks", "مكعبات تركيب"], ["Model kit", "مجسم تركيب"], ["Train set", "قطار"]]),
      childAge,
      { key: "pieces", label: "Pieces", labelAr: "عدد القطع", ranges: [50, 100, 300, 1000] },
      character, toyMaterial, forWhom,
    ],
    "board-games": [
      kind("gametype", [["Jigsaw puzzle", "بزل"], ["Card game", "لعبة ورق"], ["Chess", "شطرنج"], ["Board game", "لعبة طاولة"]]),
      childAge, players,
      { key: "pieces", label: "Pieces", labelAr: "عدد القطع", ranges: [50, 100, 300, 1000] },
      pick("language", "Language", "اللغة", [["Arabic", "العربية"], ["English", "الإنجليزية"], ["Arabic and English", "العربية والإنجليزية"]]),
      toyMaterial,
    ],
    "outdoor-play": [
      kind("playtype", [["Electric ride-on", "سيارة كهربائية"], ["Scooter", "سكوتر"], ["Tricycle", "دراجة ثلاثية"], ["Bike", "دراجة"], ["Trampoline", "ترامبولين"], ["Swing and slide", "مراجيح وزحليقة"], ["Water toys", "ألعاب مائية"], ["Sand toys", "ألعاب رمل"], ["Tent and playhouse", "خيمة وبيت لعب"]]),
      childAge,
      amount("weightlimit", "Up to", "حتى وزن", "kg", { ranges: [30, 50, 100] }),
      batteries, foldable, forWhom, colour,
    ],
    "remote-control": [
      kind("rctype", [["Drone", "درون"], ["Helicopter", "هليكوبتر"], ["Robot", "روبوت"], ["Boat", "قارب"], ["Truck", "شاحنة"], ["Car", "سيارة"]]),
      childAge, batteries,
      amount("range", "Range", "مدى التحكم", "m", { ranges: [30, 50, 100] }),
      yes("camera", "With camera", "مع كاميرا"),
      colour,
    ],
    learning: [
      kind("learningtype", [["Science kit", "أدوات علوم"], ["Montessori", "مونتيسوري"], ["Musical toy", "لعبة موسيقية"], ["Tablet and electronic", "ألعاب إلكترونية"], ["Alphabet and numbers", "حروف وأرقام"], ["Activity cube", "مكعب أنشطة"]]),
      childAge,
      pick("language", "Language", "اللغة", [["Arabic", "العربية"], ["English", "الإنجليزية"], ["Arabic and English", "العربية والإنجليزية"]]),
      pick("teaches", "Teaches", "تعلّم", [["Numbers", "الأرقام"], ["Letters", "الحروف"], ["Science", "العلوم"], ["Music", "الموسيقى"], ["Motor skills", "المهارات الحركية"]]),
      batteries, toyMaterial,
    ],
  },
  "sports-and-outdoors": {
    fitness: [
      kind("gymtype", [["Treadmill", "جهاز مشي"], ["Exercise bike", "دراجة تمرين"], ["Kettlebell", "كيتل بيل"], ["Dumbbell", "دمبل"], ["Weight plate", "أوزان"], ["Bench", "مقعد تمرين"], ["Resistance band", "حبل مقاومة"], ["Yoga mat", "سجادة يوغا"], ["Skipping rope", "حبل قفز"], ["Home gym", "جهاز رياضي متكامل"], ["Gloves and support", "قفازات ودعامات"]]),
      weightKg(5, 10, 20, 50), sportsMaterial, level,
      amount("weightlimit", "Holds up to", "يتحمل حتى", "kg", { ranges: [100, 120, 150] }),
      foldable, colour,
    ],
    cycling: [
      kind("biketype", [["Electric bike", "دراجة كهربائية"], ["Mountain bike", "دراجة جبلية"], ["Road bike", "دراجة طريق"], ["Folding bike", "دراجة قابلة للطي"], ["Kids' bike", "دراجة أطفال"], ["Helmet", "خوذة"], ["Bike accessories", "إكسسوارات دراجة"], ["Bike", "دراجة"]]),
      amount("wheel", "Wheel size", "مقاس العجلة", "in", { step: 0.1, choices: ["12", "16", "20", "24", "26", "27.5", "29"] }),
      forWhom, sportsMaterial,
      { key: "gears", label: "Gears", labelAr: "عدد السرعات", ranges: [2, 7, 18, 21] },
      foldable, colour,
    ],
    camping: [
      kind("camptype", [["Sleeping bag", "كيس نوم"], ["Tent", "خيمة"], ["Cool box", "ثلاجة رحلات"], ["Grill", "شواية ومنقل"], ["Lantern and torch", "فانوس وكشاف"], ["Camping chair and table", "كراسي وطاولات رحلات"], ["Flask", "ترمس"], ["Backpack", "حقيبة رحلات"], ["Camping stove", "موقد رحلات"]]),
      { key: "sleeps", label: "Sleeps", labelAr: "يتسع لـ", choices: ["2", "4", "6", "8", "10"] },
      weightKg(1, 3, 10, 20),
      amount("capacity", "Capacity", "السعة", "L", { ranges: [10, 25, 50] }),
      yes("waterproof", "Waterproof", "مقاوم للماء"),
      foldable, colour,
    ],
    "team-sports": [
      pick("sport", "Sport", "الرياضة", [["Football", "كرة القدم"], ["Basketball", "كرة السلة"], ["Volleyball", "الكرة الطائرة"], ["Padel", "البادل"], ["Tennis", "التنس"], ["Table tennis", "تنس الطاولة"], ["Badminton", "الريشة الطائرة"]]),
      kind("gear", [["Racket", "مضرب"], ["Goal", "مرمى"], ["Net", "شبكة"], ["Shoes", "أحذية"], ["Bag", "حقيبة"], ["Gloves and guards", "قفازات وواقيات"], ["Ball", "كرة"]]),
      { ...size, choices: ["3", "4", "5", "6", "7"] },
      level, sportsMaterial, colour,
    ],
    "water-sports": [
      kind("watertype", [["Life jacket", "سترة نجاة"], ["Paddle board", "لوح تجديف"], ["Kayak", "كاياك"], ["Snorkel set", "طقم غطس"], ["Goggles", "نظارة سباحة"], ["Fins", "زعانف"], ["Wetsuit", "بدلة غطس"], ["Pool", "مسبح"], ["Float", "عوامة"]]),
      size, forWhom, level, sportsMaterial, colour,
    ],
    fishing: [
      kind("fishingtype", [["Fishing set", "طقم صيد"], ["Reel", "بكرة صيد"], ["Rod", "سنارة"], ["Lure and bait", "طعم"], ["Hook", "شص"], ["Line", "خيط صيد"], ["Net", "شبكة"], ["Tackle box", "صندوق عدة"]]),
      amount("length", "Length", "الطول", "m", { step: 0.1, ranges: [1.8, 2.4, 3] }),
      sportsMaterial, weightKg(1, 3, 10), level, colour,
    ],
  },
  automotive: {
    "car-accessories": [
      kind("cartype", [["Seat cover", "غطاء مقعد"], ["Floor mat", "دواسات"], ["Steering cover", "غطاء دركسون"], ["Phone holder", "حامل جوال"], ["Sunshade", "مظلة سيارة"], ["Car organiser", "منظم سيارة"], ["Car cover", "غطاء سيارة"], ["Air freshener", "معطر سيارة"], ["Cushion", "وسادة"]]),
      fits, placeInCar,
      material(["Leather", "جلد"], ["Rubber", "مطاط"], ["Fabric", "قماش"], ["Plastic", "بلاستيك"], ["Silicone", "سيليكون"]),
      colour,
    ],
    "car-care": [
      kind("caretype", [["Car shampoo", "شامبو سيارة"], ["Wax and polish", "شمع وملمع"], ["Tyre shine", "ملمع إطارات"], ["Glass cleaner", "منظف زجاج"], ["Interior cleaner", "منظف داخلي"], ["Microfibre cloth", "منشفة مايكروفايبر"], ["Pressure washer", "مضخة غسيل"], ["Brush and sponge", "فرشاة وإسفنج"]]),
      placeInCar, carVolume,
      pick("form", "Form", "الشكل", [["Liquid", "سائل"], ["Spray", "بخاخ"], ["Paste", "معجون"], ["Wipes", "مناديل"]]),
    ],
    "car-electronics": [
      kind("cargadget", [["Dash cam", "داش كام"], ["Jump starter", "جهاز اشتراك"], ["Tyre inflator", "منفاخ إطارات"], ["Car charger", "شاحن سيارة"], ["Inverter", "محول كهرباء"], ["Car speaker", "سماعات سيارة"], ["Car screen", "شاشة سيارة"], ["GPS tracker", "جهاز تتبع"], ["Parking sensor", "حساس وقوف"]]),
      fits, carVoltage, resolution,
      amount("screen", "Screen size", "حجم الشاشة", "in", { step: 0.1, ranges: [3, 7, 9, 10] }),
      amount("power", "Power", "القدرة", "W", { ranges: [30, 100, 300, 1000] }),
      pick("carlink", "Connection", "الاتصال", [["Bluetooth", "بلوتوث"], ["USB", "USB"], ["Wi-Fi", "واي فاي"], ["Wired", "سلكي"]]),
    ],
    parts: [
      kind("parttype", [["Tyre", "إطار"], ["Car battery", "بطارية سيارة"], ["Brake pads", "فحمات"], ["Filter", "فلتر"], ["Wiper", "مساحات"], ["Light", "إضاءة"], ["Spark plug", "بواجي"], ["Wheel", "رنق"]]),
      fits,
      { key: "tyresize", label: "Tyre size", labelAr: "مقاس الإطار" },
      { key: "rim", label: "Rim size", labelAr: "مقاس الرنق", unit: "in", choices: ["15", "16", "17", "18", "19", "20"] },
      carVoltage, placeInCar,
    ],
    oils: [
      kind("oiltype", [["Engine oil", "زيت محرك"], ["Transmission oil", "زيت قير"], ["Brake fluid", "سائل فرامل"], ["Coolant", "سائل تبريد"], ["Additive", "إضافات"]]),
      offer("viscosity", "Viscosity", "اللزوجة", [["0W-20", "0W-20"], ["5W-20", "5W-20"], ["5W-30", "5W-30"], ["5W-40", "5W-40"], ["10W-40", "10W-40"], ["20W-50", "20W-50"]]),
      pick("oilbase", "Oil type", "نوع الزيت", [["Fully synthetic", "صناعي بالكامل"], ["Semi-synthetic", "شبه صناعي"], ["Mineral", "معدني"]]),
      carVolume, fits,
    ],
  },
  "tools-and-home-improvement": {
    "power-tools": [
      kind("tooltype", [["Drill", "دريل"], ["Impact driver", "مفك كهربائي"], ["Angle grinder", "صاروخ"], ["Saw", "منشار"], ["Sander", "صنفرة"], ["Heat gun", "مسدس حرارة"], ["Rotary hammer", "هلتي"], ["Compressor", "كمبروسر"], ["Welder", "ماكينة لحام"], ["Tool set", "طقم عدة"]]),
      pick("powersource", "Power source", "مصدر الطاقة", [["Corded", "سلكي"], ["Cordless", "لاسلكي"]]),
      amount("power", "Power", "القدرة", "W", { ranges: [500, 750, 1000, 1500] }),
      voltage("12", "18", "20", "220"),
      yes("batteryincluded", "Battery included", "البطارية مرفقة"),
      yes("brushless", "Brushless", "بدون فحمات"),
      pick("userlevel", "For", "مناسب لـ", [["Home use", "الاستخدام المنزلي"], ["Professional", "المحترفين"]]),
    ],
    "hand-tools": [
      kind("handtype", [["Tool kit", "طقم عدة"], ["Screwdriver", "مفك"], ["Wrench", "مفتاح ربط"], ["Pliers", "زرادية"], ["Hammer", "شاكوش"], ["Tape measure", "متر قياس"], ["Knife and cutter", "سكين وقاطع"], ["Ladder", "سلم"], ["Tool box", "صندوق عدة"]]),
      { key: "pieces", label: "Pieces", labelAr: "عدد القطع", ranges: [2, 10, 50, 100] },
      toolMaterial, useWhere, colour,
    ],
    garden: [
      kind("gardentype", [["Lawn mower", "جزازة عشب"], ["Hose", "خرطوم"], ["Sprinkler", "رشاش"], ["Seeds", "بذور"], ["Soil and fertiliser", "تربة وسماد"], ["Plant pot", "أصيص"], ["Garden tools", "أدوات حديقة"], ["Outdoor furniture", "أثاث حديقة"], ["Artificial grass", "عشب صناعي"]]),
      pick("powersource", "Power source", "مصدر الطاقة", [["Corded", "سلكي"], ["Cordless", "لاسلكي"]]),
      amount("length", "Length", "الطول", "m", { step: 0.1, ranges: [10, 20, 50] }),
      amount("power", "Power", "القدرة", "W", { ranges: [500, 1000, 1500] }),
      toolMaterial, colour,
    ],
    electrical: [
      kind("electrictype", [["Spotlight", "كشاف"], ["LED strip", "شريط LED"], ["Bulb", "لمبة"], ["Extension lead", "توصيلة"], ["Smart plug", "فيش ذكي"], ["Socket and switch", "أفياش ومفاتيح"], ["Wire", "أسلاك"], ["Torch", "كشاف يدوي"], ["Battery", "بطاريات"]]),
      pick("light", "Light colour", "لون الإضاءة", [["Warm white", "أبيض دافئ"], ["Cool white", "أبيض بارد"], ["Daylight", "ضوء النهار"], ["Colour", "ملوّن"]]),
      amount("power", "Power", "القدرة", "W", { ranges: [5, 10, 20, 50] }),
      pick("base", "Bulb base", "قاعدة اللمبة", [["E27", "E27"], ["E14", "E14"], ["GU10", "GU10"], ["B22", "B22"]]),
      useWhere,
      yes("smart", "Phone control", "تحكم من الجوال"),
      amount("length", "Length", "الطول", "m", { step: 0.1, ranges: [2, 5, 10] }),
      voltage("12", "24", "220"),
    ],
    paint: [
      kind("painttype", [["Primer", "برايمر"], ["Spray paint", "بخاخ صبغ"], ["Wall paint", "صبغ جدران"], ["Wood paint", "صبغ خشب"], ["Wallpaper", "ورق جدران"], ["Roller and brush", "رول وفرشاة"], ["Putty and filler", "معجون"], ["Tape", "لاصق"]]),
      colour,
      pick("finish", "Finish", "اللمسة النهائية", [["Matte", "مطفي"], ["Satin", "ساتان"], ["Gloss", "لامع"]]),
      useWhere, paintVolume,
      pick("paintbase", "Base", "الأساس", [["Water based", "مائي"], ["Oil based", "زيتي"]]),
    ],
    safety: [
      kind("safetytype", [["Security camera", "كاميرا مراقبة"], ["Smart lock", "قفل ذكي"], ["Lock", "قفل"], ["Safe", "خزنة"], ["Smoke detector", "كاشف دخان"], ["Fire extinguisher", "طفاية حريق"], ["Alarm", "جرس إنذار"], ["Gloves", "قفازات"], ["Helmet and vest", "خوذة وسترة"]]),
      pick("unlock", "Opens with", "طريقة الفتح", [["Key", "مفتاح"], ["Code", "رمز"], ["Fingerprint", "بصمة"], ["Phone", "جوال"], ["Card", "بطاقة"]]),
      useWhere, toolMaterial,
      yes("smart", "Phone control", "تحكم من الجوال"),
      colour,
    ],
  },
  "pet-supplies": {
    cats: [
      kind("cattype", [["Litter box", "صندوق رمل"], ["Litter", "رمل قطط"], ["Wet food", "طعام رطب"], ["Dry food", "طعام جاف"], ["Treats", "مكافآت"], ["Scratcher", "مخدش"], ["Bed", "سرير"], ["Toy", "لعبة"], ["Carrier", "حقيبة نقل"], ["Bowl and fountain", "أوعية ونوافير"], ["Grooming", "عناية"], ["Food", "طعام"]]),
      lifeStage, petFlavour, weightKg(1, 2, 5, 10),
      pick("special", "Special diet", "احتياج خاص", [["Indoor", "داخل المنزل"], ["Sterilised", "معقّم"], ["Sensitive stomach", "معدة حساسة"], ["Hairball control", "كرات الشعر"], ["Grain free", "بدون حبوب"]]),
      petMaterial, colour,
    ],
    dogs: [
      kind("dogtype", [["Wet food", "طعام رطب"], ["Dry food", "طعام جاف"], ["Treats", "مكافآت"], ["Leash and harness", "رسن وحزام"], ["Collar", "طوق"], ["Kennel", "بيت كلب"], ["Bed", "سرير"], ["Toy", "لعبة"], ["Bowl", "أوعية"], ["Grooming", "عناية"], ["Food", "طعام"]]),
      lifeStage,
      pick("breedsize", "Breed size", "حجم السلالة", [["Small", "صغير"], ["Medium", "متوسط"], ["Large", "كبير"]]),
      petFlavour, weightKg(2, 5, 10, 15),
      pick("special", "Special diet", "احتياج خاص", [["Indoor", "داخل المنزل"], ["Sterilised", "معقّم"], ["Sensitive stomach", "معدة حساسة"], ["Hairball control", "كرات الشعر"], ["Grain free", "بدون حبوب"]]),
      petMaterial, colour,
    ],
    birds: [
      kind("birdtype", [["Cage", "قفص"], ["Seed and food", "حبوب وطعام"], ["Toy and perch", "ألعاب ومجاثم"], ["Feeder", "مغذي"], ["Vitamins", "فيتامينات"]]),
      pick("birdkind", "Bird", "نوع الطائر", [["Parrot", "ببغاء"], ["Budgie", "بادجي"], ["Canary", "كناري"], ["Lovebird", "طيور الحب"], ["Pigeon", "حمام"], ["Falcon", "صقر"]]),
      weightKg(1, 2, 5), petMaterial, colour,
    ],
    fish: [
      kind("fishtype", [["Filter and pump", "فلتر ومضخة"], ["Fish food", "طعام أسماك"], ["Aquarium light", "إضاءة حوض"], ["Heater", "سخان"], ["Decoration", "زينة"], ["Water care", "معالجة الماء"], ["Aquarium", "حوض سمك"]]),
      amount("tanksize", "Tank size", "حجم الحوض", "L", { ranges: [20, 60, 120, 240] }),
      pick("watertype", "Water", "نوع الماء", [["Freshwater", "مياه عذبة"], ["Marine", "مياه مالحة"]]),
      petMaterial,
    ],
    "small-animals": [
      kind("smalltype", [["Cage and hutch", "قفص وبيت"], ["Hay", "تبن"], ["Bedding", "فرشة"], ["Food", "طعام"], ["Toy and wheel", "ألعاب وعجلة"], ["Water bottle", "زجاجة ماء"]]),
      pick("animal", "Animal", "نوع الحيوان", [["Rabbit", "أرنب"], ["Hamster", "هامستر"], ["Guinea pig", "خنزير غينيا"], ["Turtle", "سلحفاة"]]),
      weightKg(1, 2, 5), petMaterial, colour,
    ],
  },
  "books-and-stationery": {
    books: [
      language,
      pick("genre", "Genre", "التصنيف", [["Fiction", "روايات"], ["Religion", "دين"], ["Self-help", "تطوير الذات"], ["Business", "أعمال"], ["History", "تاريخ"], ["Biography", "سير ذاتية"], ["Science", "علوم"], ["Cooking", "طبخ"], ["Poetry", "شعر"], ["Non-fiction", "كتب غير روائية"]]),
      author, cover, pages,
      { key: "publisher", label: "Publisher", labelAr: "دار النشر" },
    ],
    "kids-books": [
      kind("kidsbooktype", [["Colouring book", "كتاب تلوين"], ["Activity book", "كتاب أنشطة"], ["Sound book", "كتاب صوتي"], ["Board book", "كتاب مقوى"], ["Story book", "قصة"]]),
      language, childAge, author, cover,
    ],
    school: [
      kind("schooltype", [["School bag", "حقيبة مدرسية"], ["Pencil case", "مقلمة"], ["Lunch box", "علبة طعام"], ["Water bottle", "زجاجة ماء"], ["Geometry set", "طقم هندسة"], ["Calculator", "آلة حاسبة"], ["Eraser and sharpener", "ممحاة ومبراة"], ["School set", "طقم مدرسي"]]),
      childAge, forWhom, character, packOf, colour,
    ],
    office: [
      kind("officetype", [["Printer paper", "ورق طباعة"], ["Ink and toner", "حبر"], ["Folder and file", "ملفات"], ["Stapler and punch", "دباسة وخرامة"], ["Envelope", "ظروف"], ["Sticky notes", "ملاحظات لاصقة"], ["Calculator", "آلة حاسبة"], ["Desk organiser", "منظم مكتب"], ["Shredder", "آلة تمزيق ورق"], ["Whiteboard", "سبورة بيضاء"]]),
      pick("paper", "Paper size", "مقاس الورق", [["A3", "A3"], ["A4", "A4"], ["A5", "A5"], ["A6", "A6"]]),
      packOf, colour,
    ],
    "pens-and-notebooks": [
      kind("pentype", [["Fountain pen", "قلم حبر سائل"], ["Highlighter", "هايلايتر"], ["Marker", "ماركر"], ["Pencil", "قلم رصاص"], ["Planner and diary", "أجندة ومفكرة"], ["Notebook", "دفتر"], ["Pen", "قلم"]]),
      colour,
      pick("paper", "Paper size", "مقاس الورق", [["A3", "A3"], ["A4", "A4"], ["A5", "A5"], ["A6", "A6"]]),
      pick("ruling", "Pages", "نوع الصفحات", [["Lined", "مسطر"], ["Plain", "سادة"], ["Dotted", "منقط"], ["Squared", "مربعات"]]),
      cover, pages, packOf,
    ],
    "art-and-craft": [
      kind("arttype", [["Watercolour", "ألوان مائية"], ["Acrylic paint", "ألوان أكريليك"], ["Oil paint", "ألوان زيتية"], ["Crayon and colouring", "ألوان تلوين"], ["Canvas", "كانفاس"], ["Sketchbook", "دفتر رسم"], ["Brush", "فرشاة"], ["Clay", "صلصال"], ["Easel", "حامل لوحات"], ["Craft kit", "طقم أشغال"]]),
      childAge, packOf,
      pick("artlevel", "Level", "المستوى", [["Children", "أطفال"], ["Beginner", "مبتدئ"], ["Professional", "محترف"]]),
      colour,
    ],
  },
};

/** A subcategory's own rows, in the order its page draws them as filters. */
export function subcategoryFields(departmentSlug: string | null | undefined, subSlug: string | null | undefined): AttributeField[] {
  if (!departmentSlug || !subSlug) return [];
  return SUBCATEGORY_FIELDS[departmentSlug]?.[subSlug] ?? [];
}
