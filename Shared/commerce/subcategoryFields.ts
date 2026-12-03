/**
 * The rows each subcategory adds to its department's, and the filters its
 * page offers — on the owner's word: "in any subcategory, it must show
 * filter options specific to that category only. So for mobile phones as an
 * example, it should show all the filters for mobile phones."
 *
 * A department's own rows (`ATTRIBUTE_SCHEMA`) are what every product in it
 * is asked; these are what a phone is asked and a camera is not. The product
 * editor offers them once the product's Type names the subcategory
 * (`fieldsFor(department, sub)`), so the filters have something to read; and
 * a subcategory's page draws exactly these as its own filter chips, in this
 * order.
 *
 * **A key means one thing within a department.** `fieldFor(department, key)`
 * finds a row by its key across the department and every subcategory of it —
 * which is how a product page labels a row without knowing the subcategory —
 * so a key used twice in one department is the same field, word for word
 * (`subcategoryFields.test.ts` holds it). Two departments may use one key for
 * different things: Electronics' storage is gigabytes and Grocery's is how a
 * thing is kept.
 *
 * **A variant's option counts as the row it names.** A phone sold in 128 GB
 * and 256 GB keeps its storage as variants, not a row; an option named the
 * field's label in either language, its key or one of its `aliases` is read
 * as that field (`specValuesOf` in `browse.ts`), so one Storage filter finds
 * both, and the page draws no second chip for the option.
 *
 * Deliberately few. A filter a shopper never presses is a chip in the way,
 * and a row nobody answers is a blank on a product page.
 */
import type { AttributeField } from "./attributeSchema.js";

const yesNo = { options: ["Yes", "No"], optionsAr: ["نعم", "لا"] };

/* Rows several departments ask in the same words. Each department keeps its
   own copy of any it uses, so a key means one thing inside it. */
const colour: AttributeField = { key: "colour", label: "Colour", labelAr: "اللون", aliases: ["Color", "Colors", "Colours", "لون", "الألوان"] };
const size: AttributeField = { key: "size", label: "Size", labelAr: "المقاس", aliases: ["Sizes", "المقاسات", "مقاس"] };
const material: AttributeField = { key: "material", label: "Material", labelAr: "الخامة" };
const forWhom: AttributeField = {
  key: "for", label: "For", labelAr: "لمن",
  options: ["Women", "Men", "Unisex", "Girls", "Boys"],
  optionsAr: ["نساء", "رجال", "للجنسين", "بنات", "أولاد"],
  aliases: ["Gender", "الجنس"],
};
const age: AttributeField = { key: "age", label: "Age range", labelAr: "العمر المناسب", aliases: ["Age", "العمر"] };
const fit: AttributeField = { key: "fit", label: "Fit", labelAr: "القَصّة", options: ["Regular", "Slim", "Relaxed", "Oversized"] };

/* Electronics. Memory and storage are the department's own rows, word for word. */
const ram: AttributeField = { key: "ram", label: "Memory", labelAr: "الذاكرة", unit: "GB", aliases: ["RAM", "Ram Size", "الرام"] };
const storageGb: AttributeField = { key: "storage", label: "Storage", labelAr: "السعة التخزينية", unit: "GB", aliases: ["Capacity", "السعة", "التخزين"] };
const screen: AttributeField = { key: "screen", label: "Screen size", labelAr: "حجم الشاشة", unit: "in", aliases: ["Screen", "Display", "الشاشة"] };
const os: AttributeField = { key: "os", label: "Operating system", labelAr: "نظام التشغيل", aliases: ["OS"] };
const network: AttributeField = { key: "network", label: "Network", labelAr: "الشبكة", options: ["4G", "5G"], optionsAr: ["4G", "5G"] };
const cellular: AttributeField = {
  key: "cellular", label: "Connection", labelAr: "الاتصال",
  options: ["Wi-Fi only", "Wi-Fi + Cellular"], optionsAr: ["واي فاي فقط", "واي فاي وشبكة خلوية"],
};
const processor: AttributeField = { key: "processor", label: "Processor", labelAr: "المعالج", aliases: ["CPU"] };
const connection: AttributeField = {
  key: "connection", label: "Connection", labelAr: "التوصيل",
  options: ["Wired", "Wireless"], optionsAr: ["سلكي", "لاسلكي"],
};
const noiseCancelling: AttributeField = { key: "anc", label: "Noise cancelling", labelAr: "عزل الضوضاء", ...yesNo };
const battery: AttributeField = { key: "battery", label: "Battery life", labelAr: "عمر البطارية", unit: "h" };
const worksWith: AttributeField = {
  key: "workswith", label: "Works with", labelAr: "يعمل مع",
  options: ["iPhone", "Android", "iPhone and Android"], optionsAr: ["آيفون", "أندرويد", "آيفون وأندرويد"],
};
const resolution: AttributeField = { key: "resolution", label: "Resolution", labelAr: "الدقة", options: ["HD", "Full HD", "4K", "8K"], optionsAr: ["HD", "Full HD", "4K", "8K"] };
const smartTv: AttributeField = { key: "smarttv", label: "Smart TV", labelAr: "تلفاز ذكي", ...yesNo };
const cameraType: AttributeField = {
  key: "cameratype", label: "Camera type", labelAr: "نوع الكاميرا",
  options: ["Mirrorless", "DSLR", "Compact", "Action", "Instant", "Security", "Drone"],
  optionsAr: ["بدون مرآة", "DSLR", "مدمجة", "رياضية", "فورية", "مراقبة", "درون"],
};
const megapixels: AttributeField = { key: "megapixels", label: "Megapixels", labelAr: "الميغابكسل", unit: "MP" };
const platform: AttributeField = {
  key: "platform", label: "Platform", labelAr: "المنصة",
  options: ["PlayStation", "Xbox", "Nintendo Switch", "PC"], optionsAr: ["بلايستيشن", "إكس بوكس", "نينتندو سويتش", "الحاسوب"],
};
const connector: AttributeField = {
  key: "connector", label: "Connector", labelAr: "المنفذ",
  options: ["USB-C", "Lightning", "Micro-USB", "USB-A", "Wireless"], optionsAr: ["USB-C", "Lightning", "Micro-USB", "USB-A", "لاسلكي"],
};
const compatible: AttributeField = { key: "compatible", label: "Compatible with", labelAr: "متوافق مع" };

/* Home & kitchen. Material, capacity and power are the department's own rows. */
const capacityL: AttributeField = { key: "capacity", label: "Capacity", labelAr: "السعة", unit: "L" };
const powerW: AttributeField = { key: "power", label: "Power", labelAr: "القدرة", unit: "W" };
const pieces: AttributeField = { key: "pieces", label: "Pieces", labelAr: "عدد القطع" };
const dishwasher: AttributeField = { key: "dishwasher", label: "Dishwasher safe", labelAr: "آمن في غسالة الصحون", ...yesNo };
const assembly: AttributeField = {
  key: "assembly", label: "Assembly", labelAr: "التركيب",
  options: ["Assembled", "Needs assembly"], optionsAr: ["مركّب", "يحتاج إلى تركيب"],
};
const room: AttributeField = {
  key: "room", label: "Room", labelAr: "الغرفة",
  options: ["Living room", "Bedroom", "Kitchen", "Bathroom", "Outdoor"],
  optionsAr: ["غرفة المعيشة", "غرفة النوم", "المطبخ", "الحمّام", "الخارج"],
};
const bedSize: AttributeField = {
  key: "bedsize", label: "Bed size", labelAr: "مقاس السرير",
  options: ["Single", "Double", "Queen", "King"], optionsAr: ["مفرد", "مزدوج", "كوين", "كينج"],
};
const scent: AttributeField = { key: "scent", label: "Scent", labelAr: "الرائحة" };

/* Beauty. Volume and skin type are the department's own rows. */
const volumeMl: AttributeField = { key: "volume", label: "Volume", labelAr: "الحجم", unit: "ml" };
const skinType: AttributeField = { key: "skintype", label: "Skin type", labelAr: "نوع البشرة" };
const concern: AttributeField = {
  key: "concern", label: "Concern", labelAr: "المشكلة",
  options: ["Dryness", "Oiliness", "Acne", "Ageing", "Dark spots", "Sensitivity"],
  optionsAr: ["الجفاف", "الدهون", "حب الشباب", "علامات التقدم في السن", "البقع الداكنة", "الحساسية"],
};
const shade: AttributeField = { key: "shade", label: "Shade", labelAr: "الدرجة" };
const makeupFinish: AttributeField = {
  key: "finish", label: "Finish", labelAr: "اللمسة النهائية",
  options: ["Matte", "Satin", "Glossy", "Natural"], optionsAr: ["مطفي", "ساتان", "لامع", "طبيعي"],
};
const hairType: AttributeField = {
  key: "hairtype", label: "Hair type", labelAr: "نوع الشعر",
  options: ["Straight", "Wavy", "Curly", "All hair types"], optionsAr: ["ناعم", "مموج", "مجعد", "جميع أنواع الشعر"],
};
const concentration: AttributeField = {
  key: "concentration", label: "Concentration", labelAr: "التركيز",
  options: ["Eau de parfum", "Eau de toilette", "Parfum", "Oil", "Bakhoor"],
  optionsAr: ["أو دو بارفان", "أو دو تواليت", "بارفان", "دهن", "بخور"],
};

/* Grocery. Origin and storage are the department's own rows. */
const origin: AttributeField = { key: "origin", label: "Country of origin", labelAr: "بلد المنشأ" };
const keptHow: AttributeField = { key: "storage", label: "Storage", labelAr: "طريقة الحفظ", options: ["Ambient", "Chilled", "Frozen"] };
const organic: AttributeField = { key: "organic", label: "Organic", labelAr: "عضوي", ...yesNo };
const packSize: AttributeField = { key: "packsize", label: "Pack size", labelAr: "حجم العبوة" };

/* Health & wellness. Form and count are the department's own rows. */
const form: AttributeField = {
  key: "form", label: "Form", labelAr: "الشكل",
  options: ["Tablets", "Capsules", "Powder", "Liquid", "Gummies"], optionsAr: ["أقراص", "كبسولات", "بودرة", "سائل", "حلوى مضغ"],
};
const count: AttributeField = { key: "count", label: "Pack size", labelAr: "عدد الحبات" };
const flavour: AttributeField = { key: "flavour", label: "Flavour", labelAr: "النكهة", aliases: ["Flavor"] };
const netWeight: AttributeField = { key: "netweight", label: "Net weight", labelAr: "الوزن الصافي", unit: "g" };
const powerSource: AttributeField = {
  key: "powersource", label: "Power source", labelAr: "مصدر الطاقة",
  options: ["Battery", "Mains", "Rechargeable"], optionsAr: ["بطارية", "كهرباء", "قابل للشحن"],
};

/* Baby. Age and size are the department's own rows. */
const babyCount: AttributeField = { key: "count", label: "Pack size", labelAr: "عدد القطع" };
const weightLimit: AttributeField = { key: "weightlimit", label: "Up to", labelAr: "حتى وزن", unit: "kg" };
const foldable: AttributeField = { key: "foldable", label: "Foldable", labelAr: "قابل للطي", ...yesNo };
const babyVolume: AttributeField = { key: "volume", label: "Volume", labelAr: "الحجم", unit: "ml" };

/* Toys & games. Age and batteries are the department's own rows. */
const batteries: AttributeField = {
  key: "batteries", label: "Batteries", labelAr: "البطاريات",
  options: ["Not needed", "Included", "Not included"], optionsAr: ["لا تحتاج", "مرفقة", "غير مرفقة"],
};
const players: AttributeField = { key: "players", label: "Players", labelAr: "عدد اللاعبين" };

/* Sports & outdoors. Material and weight are the department's own rows. */
const weightKg: AttributeField = { key: "weight", label: "Weight", labelAr: "الوزن", unit: "kg" };
const wheel: AttributeField = { key: "wheel", label: "Wheel size", labelAr: "مقاس العجلة", unit: "in" };
const sleeps: AttributeField = { key: "sleeps", label: "Sleeps", labelAr: "يتسع لـ" };
const sport: AttributeField = {
  key: "sport", label: "Sport", labelAr: "الرياضة",
  options: ["Football", "Basketball", "Volleyball", "Padel", "Tennis"], optionsAr: ["كرة القدم", "كرة السلة", "الكرة الطائرة", "البادل", "التنس"],
};

/* Automotive. Fits and volume are the department's own rows. */
const fits: AttributeField = { key: "fits", label: "Fits", labelAr: "يناسب" };
const volumeL: AttributeField = { key: "volume", label: "Volume", labelAr: "الحجم", unit: "L" };
const carVoltage: AttributeField = { key: "voltage", label: "Voltage", labelAr: "الجهد", unit: "V" };
const tyreSize: AttributeField = { key: "tyresize", label: "Tyre size", labelAr: "مقاس الإطار" };
const viscosity: AttributeField = { key: "viscosity", label: "Viscosity", labelAr: "اللزوجة" };

/* Tools & home improvement. Power and voltage are the department's own rows. */
const voltage: AttributeField = { key: "voltage", label: "Voltage", labelAr: "الجهد", unit: "V" };
const corded: AttributeField = {
  key: "powersource", label: "Power source", labelAr: "مصدر الطاقة",
  options: ["Corded", "Cordless"], optionsAr: ["سلكي", "لاسلكي"],
};
const lightColour: AttributeField = {
  key: "light", label: "Light colour", labelAr: "لون الإضاءة",
  options: ["Warm white", "Cool white", "Daylight", "Colour"], optionsAr: ["أبيض دافئ", "أبيض بارد", "ضوء النهار", "ملوّن"],
};
const paintFinish: AttributeField = {
  key: "finish", label: "Finish", labelAr: "اللمسة النهائية",
  options: ["Matte", "Satin", "Gloss"], optionsAr: ["مطفي", "ساتان", "لامع"],
};
const paintVolume: AttributeField = { key: "volume", label: "Volume", labelAr: "الحجم", unit: "L" };

/* Pet supplies. Life stage and weight are the department's own rows. */
const lifeStage: AttributeField = {
  key: "lifestage", label: "Life stage", labelAr: "المرحلة العمرية",
  options: ["Young", "Adult", "Senior", "All ages"], optionsAr: ["صغير", "بالغ", "كبير السن", "جميع الأعمار"],
};
const breedSize: AttributeField = {
  key: "breedsize", label: "Breed size", labelAr: "حجم السلالة",
  options: ["Small", "Medium", "Large"], optionsAr: ["صغير", "متوسط", "كبير"],
};
const tankSize: AttributeField = { key: "tanksize", label: "Tank size", labelAr: "حجم الحوض", unit: "L" };

/* Books & stationery. Author, language and pages are the department's own rows. */
const language: AttributeField = {
  key: "language", label: "Language", labelAr: "اللغة",
  options: ["Arabic", "English", "Arabic and English"], optionsAr: ["العربية", "الإنجليزية", "العربية والإنجليزية"],
};
const author: AttributeField = { key: "author", label: "Author", labelAr: "المؤلف" };
const pages: AttributeField = { key: "pages", label: "Pages", labelAr: "عدد الصفحات" };
const genre: AttributeField = {
  key: "genre", label: "Genre", labelAr: "التصنيف",
  options: ["Fiction", "Non-fiction", "Religion", "History", "Self-help", "Cooking", "Business"],
  optionsAr: ["روايات", "كتب غير روائية", "دين", "تاريخ", "تطوير الذات", "طبخ", "أعمال"],
};

/** Each department's subcategories' own rows, by department slug and subcategory slug. */
export const SUBCATEGORY_FIELDS: Record<string, Record<string, AttributeField[]>> = {
  electronics: {
    phones: [storageGb, ram, screen, os, network, colour],
    tablets: [storageGb, ram, screen, os, cellular, colour],
    computers: [processor, ram, storageGb, screen, os, colour],
    audio: [connection, noiseCancelling, battery, colour],
    wearables: [worksWith, screen, battery, colour],
    tv: [screen, resolution, smartTv],
    cameras: [cameraType, megapixels, connection],
    gaming: [platform, storageGb, colour],
    accessories: [compatible, connector, colour],
  },
  "home-and-kitchen": {
    "kitchen-appliances": [powerW, capacityL, colour],
    cookware: [material, pieces, dishwasher],
    furniture: [material, colour, assembly],
    decor: [material, colour, room],
    bedding: [bedSize, material, colour],
    "home-appliances": [powerW, capacityL, colour],
    cleaning: [capacityL, scent],
  },
  beauty: {
    skincare: [skinType, concern, volumeMl],
    makeup: [shade, makeupFinish, skinType],
    haircare: [hairType, volumeMl],
    fragrance: [forWhom, concentration, volumeMl],
    "personal-care": [forWhom, volumeMl],
  },
  style: {
    women: [size, colour, fit, material],
    men: [size, colour, fit, material],
    kids: [forWhom, age, size, colour],
    shoes: [size, colour, forWhom],
    bags: [colour, material, forWhom],
    accessories: [colour, material, forWhom],
    sportswear: [size, colour, forWhom],
  },
  grocery: {
    fresh: [origin, organic],
    pantry: [origin, packSize, organic],
    dairy: [keptHow, origin],
    bakery: [keptHow, origin],
    snacks: [origin, packSize],
    beverages: [packSize, origin],
    meat: [keptHow, origin],
  },
  "health-and-wellness": {
    vitamins: [form, count],
    "sports-nutrition": [form, flavour, netWeight],
    "medical-devices": [powerSource],
    "first-aid": [count],
    "eye-care": [count],
    wellness: [powerSource, scent],
  },
  baby: {
    diapers: [size, age, babyCount],
    feeding: [age, material],
    strollers: [age, weightLimit, foldable],
    nursery: [age, material, colour],
    "bath-and-care": [age, babyVolume],
    "baby-clothing": [size, age, colour, forWhom],
  },
  "toys-and-games": {
    dolls: [age, forWhom],
    building: [age, pieces],
    "board-games": [age, players],
    "outdoor-play": [age, colour],
    "remote-control": [age, batteries],
    learning: [age, batteries],
  },
  "sports-and-outdoors": {
    fitness: [weightKg, material],
    cycling: [wheel, material, colour],
    camping: [sleeps, weightKg],
    "team-sports": [sport, size],
    "water-sports": [size, material],
    fishing: [material, weightKg],
  },
  automotive: {
    "car-accessories": [fits, colour],
    "car-care": [volumeL],
    "car-electronics": [fits, carVoltage],
    parts: [fits, tyreSize],
    oils: [volumeL, viscosity],
  },
  "tools-and-home-improvement": {
    "power-tools": [powerW, voltage, corded],
    "hand-tools": [pieces, material],
    garden: [powerW, material],
    electrical: [powerW, voltage, lightColour],
    paint: [colour, paintFinish, paintVolume],
    safety: [material],
  },
  "pet-supplies": {
    cats: [lifeStage, weightKg, flavour],
    dogs: [lifeStage, breedSize, weightKg],
    birds: [weightKg],
    fish: [tankSize],
    "small-animals": [weightKg],
  },
  "books-and-stationery": {
    books: [language, author, genre],
    "kids-books": [language, age],
    school: [colour, age],
    office: [colour],
    "pens-and-notebooks": [colour, pages],
    "art-and-craft": [age, colour],
  },
};

/** A subcategory's own rows, in the order its page draws them as filters. */
export function subcategoryFields(departmentSlug: string | null | undefined, subSlug: string | null | undefined): AttributeField[] {
  if (!departmentSlug || !subSlug) return [];
  return SUBCATEGORY_FIELDS[departmentSlug]?.[subSlug] ?? [];
}
