/**
 * The iOS app's copy of the rules in `Shared/`, as JSON it can read.
 *
 * Swift cannot import TypeScript, and a second hand-written copy of the
 * departments, the governorates or the dictionary would drift the first time
 * one side changed. So the app reads files generated from the same modules the
 * web and the server import, and `exportShared.test.ts` fails while a
 * committed file differs from what this would write — the rule
 * `docs/schema-audit.sql` already follows.
 *
 * Every string the app shows is a key in `Shared/i18n/dictionary.ts` or, for
 * the portal, `portalMessages.ts`, in both languages, so the dictionary's own
 * tests (no untranslated Arabic, the same placeholders on both sides, no key
 * nothing uses) cover the app's copy too. The app reads them as one file, in
 * key order, so a key moving between the two files changes nothing here.
 *
 * The web's pictures come across the same way (`buildAssets`): the logo, the
 * department art, each subcategory's own picture, NetLet's street and the
 * home page's slides are copied byte
 * for byte from `Frontend/Web` into `NetLet/Resources/Web/`, under names that
 * say what each is, with `assets.json` saying which is which and the slides'
 * order. A picture replaced on the web is replaced in the app by running this,
 * and the test fails until it has been.
 *
 *     pnpm ios:resources            # write the files
 *     pnpm ios:resources --check    # fail when they are stale
 */
import { filterTable } from "../../../Shared/commerce/filterFields.js";
import { HOME_BANNER_ASPECT, HOME_BANNER_DEFAULT_LINK, HOME_BANNER_HOST, HOME_BANNER_LINK_MAX, HOME_BANNER_LINK_TYPED_MAX, HOME_BANNER_MAX_WIDTH, HOME_BANNER_MIN_WIDTH, HOME_BANNER_NAME_MAX, MAX_HOME_BANNERS } from "../../../Shared/commerce/homeBanner.js";
import { PORTAL_SEARCH_KINDS, PORTAL_SEARCH_MAX, PORTAL_SEARCH_MIN, PORTAL_SEARCH_NEEDS } from "../../../Shared/inventory/portalSearch.js";
import { RETURN_DESK_PAGE } from "../../../Shared/commerce/returnRequests.js";
import { AUDIT_AREAS } from "../../../Shared/inventory/auditAreas.js";
import { PRODUCT_SORTS } from "../../../Shared/inventory/productSort.js";
import { BUNDLE_NOTE_MAX } from "../../../Shared/commerce/bundles.js";
import {
  ORDER_DATE_CHOICES, ORDER_LISTS, ORDER_PAYMENTS, ORDER_PERIODS, ORDER_SEARCH_MAX, ORDER_SORTS, ORDER_STATUSES, ORDER_TABS, ORDER_TOTAL_BANDS, ORDER_TOTALS,
} from "../../../Shared/commerce/orderFilters.js";
import { DISPLAY_CURRENCIES, REFERENCE_RATES, RATES_AS_OF, minorDigits } from "../../../Shared/commerce/currency.js";
import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import path from "node:path";
import { en, ar } from "../../../Shared/i18n/everyMessage.js";
import { PLURAL_FORMS } from "../../../Shared/i18n/plurals.js";
import { COMMON_PASSWORDS, MIN_PASSWORD_LENGTH } from "../../../Shared/auth/passwordStrength.js";
import { DEPARTMENTS } from "../../../Shared/commerce/departments.js";
import { everySubcategory, subcategoryArtArrived, subcategoryArtPath } from "../../../Shared/commerce/subcategoryPictures.js";
import { OCCASIONS } from "../../../Shared/commerce/occasions.js";
import { subcategoriesOf } from "../../../Shared/commerce/subcategories.js";
import { AREAS, PART_KEYS, PART_LABEL_AR, PART_LABEL_EN, PART_MAX, REQUIRED_PARTS } from "../../../Shared/commerce/kuwaitAddress.js";
import { GOVERNORATE_CENTRES, KUWAIT_BOUNDS, KUWAIT_CENTRE } from "../../../Shared/commerce/geo.js";
import { kuwaitDeliveryZones } from "../../../Shared/customer.js";
import { MAX_LINE_QUANTITY } from "../../../Shared/commerce/types.js";
import { MAX_DESCRIPTION, MAX_PHOTOS, MAX_SKU, MAX_STOCK, MAX_TITLE, WARRANTY_REQUIRED_DEPARTMENTS } from "../../../Shared/inventory/productDraft.js";
import { MAX_EDGE, MAX_UPLOAD_BYTES, MIN_EDGE } from "../../../Shared/commerce/media.js";
import { RETURN_WINDOW_DAYS } from "../../../Shared/commerce/returns.js";
import { COOKIE_NAME } from "../../../Shared/const.js";
import { NETLET_CONTACT } from "../../../Shared/commerce/contact.js";
import { MAX_ADDRESSES, MAX_LABEL, MAX_LINE, MAX_NOTES as MAX_ADDRESS_NOTES } from "../../../Shared/commerce/addresses.js";
import { defaultNotificationPreferences, notificationKinds, notificationLabelKeys } from "../../../Shared/customer.js";
import { MONEY_PARAMS } from "../../../Shared/commerce/notices.js";
import { MAX_OPEN_CONVERSATIONS, MAX_SUPPORT_MESSAGE, SUPPORT_TOPICS } from "../../../Shared/commerce/support.js";
import { GUIDE_SUMMARY_MAX, GUIDE_TITLE_MAX, GUIDE_TOPIC_MAX, MAX_GUIDE_STEPS, STEP_BODY_MAX, STEP_TITLE_MAX } from "../../../Shared/commerce/guides.js";
import { MAX_OCCASION_DAYS, MAX_OCCASION_PRODUCTS, OCCASION_SLUG_MAX, OCCASION_TITLE_MAX } from "../../../Shared/commerce/occasionDesk.js";
import { MAX_REVIEW_BODY, MAX_REVIEW_PHOTOS, MAX_REVIEW_TITLE, RATING_MAX, REVIEW_PAGE } from "../../../Shared/commerce/reviews.js";
import { MAX_PROFILE_PHOTO_BYTES, PROFILE_PHOTO_EDGE } from "../../../Shared/commerce/profilePhoto.js";
import { MAX_AFFILIATE_PERCENT, MIN_AFFILIATE_PAYOUT_FILS } from "../../../Shared/commerce/affiliate.js";
import { MAX_GRANT_MONTHS, MAX_GRANT_NOTE } from "../../../Shared/commerce/membership.js";
import { VOUCHER_KINDS } from "../../../Shared/commerce/vouchers.js";
import { FILS_PER_POINT, MIN_CASH_OUT_POINTS, PRODUCT_LINK_DAYS } from "../../../Shared/commerce/referral.js";
import { CLAIM_HOLD_DAYS, GIVER_NAME_MAX, MAX_ITEMS_PER_LIST, MAX_LISTS_PER_SHOPPER } from "../../../Shared/commerce/wishlist.js";
import { ONLINE_CHECKOUT_LIVE, STORE_METHODS } from "../../../Shared/commerce/storePayments.js";
import { ASK_WINDOW_DAYS, CART_INTEREST_DAYS, MAX_NOTE as MAX_OFFER_NOTE, OFFER_WINDOW_DAYS } from "../../../Shared/commerce/priceOffers.js";
import { SUBSCRIPTION_INTERVALS } from "../../../Shared/commerce/subscriptions.js";
import { AUTO_NAME_MAX, AUTO_REPEATS, MAX_AUTO_AHEAD_DAYS, MAX_AUTO_QUANTITY } from "../../../Shared/commerce/autoPurchase.js";
import { FOLD_FROM, FOLD_MARKS, FOLD_TO, MAX_QUERY_WORDS, MAX_SEARCH_TERM } from "../../../Shared/commerce/search.js";
import { SYNONYM_GROUPS } from "../../../Shared/commerce/searchSynonyms.js";
import { HELP_GROUPS, MAX_HELP_QUESTION } from "../../../Shared/commerce/helpArticles.js";
import { LEGAL_UPDATED, PRIVACY, SELLER_TERMS, TERMS } from "../../Web/src/content/legal.js";
import { TAB_ICON_SIZE, TAB_ICON_STROKE, TAB_ICONS } from "../../Web/src/content/tabIcons.js";
import { PAYMENT_MARKS } from "../../Web/src/content/paymentMarks.js";
import { MOTION_LIMIT_MS, SELLER_TUTORIALS, SETTLE_MS } from "../../Web/src/components/admin/tutorials/sellerTutorials.js";
import { SETTLEMENT_DAYS } from "../../../Shared/commerce/payoutSchedule.js";
import { DEFAULT_COMMISSION_PERCENT } from "../../../Shared/inventory/commission.js";
import { AGREEMENT_VERSION, MAX_COMMISSION_NOTE } from "../../../Shared/inventory/sellerApplication.js";
import { DOCUMENT_KINDS, DOCUMENT_TYPES, MAX_DOCUMENT_BYTES } from "../../../Shared/inventory/applicationDocuments.js";
import { STORE_DOCUMENT_KINDS, STORE_DOCUMENT_KIND_LABEL, STORE_DOCUMENT_TITLE_MAX } from "../../../Shared/inventory/storeDocuments.js";
import {
  CATALOGUE_DIRECT_BYTES,
  CATALOGUE_NOTE_MAX,
  CATALOGUE_PART_BYTES,
  CATALOGUE_TITLE_MAX,
  MAX_CATALOGUES_PER_PRODUCT,
  MAX_CATALOGUE_BYTES,
} from "../../../Shared/inventory/productCatalogues.js";
import { MAX_RETURN_NOTE, OPEN_RETURN_STATUSES, RETURN_KINDS, RETURN_REASONS } from "../../../Shared/commerce/returnRequests.js";
import { DELIVERY_RATING_WINDOW_DAYS, MAX_DELIVERY_COMMENT } from "../../../Shared/commerce/deliveryRatings.js";
import { CLAIM_PAGE, CLAIM_WINDOW_DAYS, MAX_CLAIM_DESCRIPTION } from "../../../Shared/commerce/damageClaims.js";
import { DEPARTMENT_QUESTIONS, MAX_DESCRIPTION as MAX_BRIEF_DESCRIPTION, MAX_QUESTION, MAX_SPEC_ROWS, MAX_SUGGESTIONS } from "../../../Shared/commerce/assistant.js";
import { GATEWAY_ROUTES, MAX_CHAT_TEXT, MAX_CHAT_TURNS, MAX_IMAGES, MAX_NOTES } from "../../../Shared/ai/gateway.js";
import { ADMIN_ONLY, COURIER_CAPABILITIES, GRANTABLE, NEEDS, RANK } from "../../../Shared/inventory/permissions.js";
import { AREA_CAPABILITIES, MAX_TEAM_ROLES, READY_ROLE_AREAS, READY_ROLES, ROLE_NAME_MAX, TEAM_AREAS, TEAM_MEMBER_NAME_MAX } from "../../../Shared/inventory/team.js";
import { ADMIN_MENU } from "../../Web/src/content/adminMenu.js";
import { BRAND_MAX, BULK_ACTIONS, BULK_LIMIT, MAX_PERCENT, MAX_RESTOCK, MIN_PERCENT } from "../../../Shared/inventory/productBulk.js";
import { MAX_PHOTO_CHARS, PHOTO_MAX_EDGE } from "../../../Shared/commerce/photoSearch.js";
import { FULFILMENT_STATES, nextStates } from "../../../Shared/commerce/fulfilment.js";
import { MAX_BANK_REFERENCE } from "../../../Shared/commerce/payoutRuns.js";
import { PAYOUT_HOLD_HOURS } from "../../../Shared/inventory/payoutHold.js";
import { ATTRIBUTE_SCHEMA } from "../../../Shared/commerce/attributeSchema.js";
import { SUBCATEGORY_FIELDS } from "../../../Shared/commerce/subcategoryFields.js";
import { BASE_PER_UNIT, CANONICAL, DIMENSION_OF, SELL_UNITS } from "../../../Shared/commerce/units.js";
import { STOCK_REASONS } from "../../../Shared/inventory/stockMoves.js";
import { BY_CLASS, SIZE_CLASSES } from "../../../Shared/commerce/vehicle.js";
import { DELIVERY_SPEEDS } from "../../../Shared/commerce/deliverySpeed.js";
import {
  AWARDED_BADGES, FAST_SHIPPING_HOURS, FAST_SHIPPING_MIN_DELIVERIES, FAST_SHIPPING_SHARE, FAST_SHIPPING_WINDOW_DAYS,
  HIGH_RATING_FLOOR, HIGH_RATING_MIN_REVIEWS,
} from "../../../Shared/inventory/vendorHealth.js";
import { ADDON_KINDS, ADDON_NAME_MAX, MAX_ADDONS, WARRANTY_MONTHS } from "../../../Shared/commerce/addons.js";
import { OPTION_NAME_MAX, OPTION_VALUE_MAX } from "../../../Shared/inventory/variantOptions.js";
import { MAX_SIZE_LABEL, MAX_SIZES, MEASURE_BOUNDS, MEASURES } from "../../../Shared/commerce/sizeGuide.js";
import { BULK_LIMITS, BULK_UPLOAD_LIMIT, COLUMNS, DEPARTMENT_WORDS, MAX_CATEGORISE_ROWS, templateCsv } from "../../../Shared/inventory/bulkUpload.js";
import { MAX_INBOUND_LINES, MAX_INBOUND_UNITS } from "../../../Shared/commerce/netletFulfilment.js";
import { MAX_CLAIM_RESPONSE } from "../../../Shared/commerce/damageClaims.js";
import { EARLIEST_BIRTHDAY, NAME_PART_MAX } from "../../../Shared/commerce/profileDetails.js";
import { HOME_COUNTRY, SHOP_COUNTRIES } from "../../../Shared/commerce/country.js";
import { MAX_WARRANTY_PHOTOS, MAX_WARRANTY_PROBLEM, MAX_WARRANTY_RESPONSE, MIN_WARRANTY_PROBLEM, WARRANTY_DESK_PAGE, WARRANTY_REMEDIES } from "../../../Shared/commerce/warranty.js";
import { MAX_ORDER_HELP_QUESTION, ORDER_HELP_ACTIONS, ORDER_HELP_STARTERS, ORDER_HELP_TURNS } from "../../../Shared/commerce/orderHelp.js";
import { HELP_ISSUES, ITEM_ISSUES } from "../../../Shared/commerce/selfService.js";
import { NOTICE_CATEGORIES } from "../../../Shared/commerce/noticeCategories.js";
import { ACCOUNT_PLACES } from "../../../Shared/commerce/accountSearch.js";
import {
  AD_CAPACITY, AD_RATES, AD_SLOTS, BANNER_ASPECT, BANNER_HEADLINE_MAX, BANNER_MAX_WIDTH, BANNER_MIN_WIDTH, BANNER_NOTE_MAX, MAX_AD_DAYS, MAX_AD_LEAD_DAYS,
} from "../../../Shared/commerce/adBookings.js";
import { PAY_WITHIN_DAYS, SPONSOR_MAX_RATE, SPONSOR_NOTE_MAX, SPONSOR_REFERENCE_MAX } from "../../../Shared/commerce/sponsorRequests.js";

export const OUT_DIR = path.resolve(import.meta.dirname, "../NetLet/Resources/Generated");
/** The widget extension's own copy of the few words it says (`WidgetWords.swift`). */
export const WIDGET_DIR = path.resolve(import.meta.dirname, "../NetLetWidgets/Generated");
export const ASSET_DIR = path.resolve(import.meta.dirname, "../NetLet/Resources/Web");
const RESOURCES = path.resolve(import.meta.dirname, "../NetLet/Resources");
const INFO_PLIST = path.resolve(import.meta.dirname, "../Config/Info.plist");

/**
 * Why the app asks for a permission, in both languages: iOS shows the
 * `Info.plist` sentence, translated by each `.lproj`'s `InfoPlist.strings`.
 * The sentences are dictionary keys like every other word on screen.
 */
const PERMISSIONS = {
  NSLocationWhenInUseUsageDescription: "ios.permission.location",
  NSMicrophoneUsageDescription: "ios.permission.microphone",
  NSSpeechRecognitionUsageDescription: "ios.permission.speech",
  NSCameraUsageDescription: "ios.permission.camera",
  NSFaceIDUsageDescription: "ios.permission.faceId",
} as const;

export function buildPermissionStrings(): Record<string, string> {
  const escape = (text: string) => text.replace(/\\/g, "\\\\").replace(/"/g, '\\"');
  const strings = (dictionary: Record<string, string>) =>
    Object.entries(PERMISSIONS).map(([name, key]) => `"${name}" = "${escape(dictionary[key])}";\n`).join("");
  return { "en.lproj/InfoPlist.strings": strings(en), "ar.lproj/InfoPlist.strings": strings(ar) };
}

/** The permissions `Info.plist` lacks, or carries in other words than the dictionary's English. */
function plistPermissionsStale(): string[] {
  const plist = readFileSync(INFO_PLIST, "utf-8");
  return Object.entries(PERMISSIONS)
    .filter(([name, key]) => !plist.includes(`<key>${name}</key>\n\t<string>${en[key]}</string>`))
    .map(([name]) => `Config/Info.plist (${name})`);
}
const WEB = path.resolve(import.meta.dirname, "../../Web");

/** A picture file the web draws, as the web finds it. */
const PICTURE = /\.(webp|png|jpe?g)$/i;

/**
 * Every picture the app draws from the web, by the name it has in the app's
 * bundle (which is flat, so each name says where it came from) and the file
 * it is copied from. The slides are the street, then `assets/hero/` in
 * file-name order — `heroSlides` in `brandAssets.ts`.
 */
export function buildAssets(): { files: Record<string, string>; manifest: { logo: string; footerLogo: string; groceriesLogo: string; groceriesLogoWhite: string; heroSlides: string[]; departments: Record<string, string>; subcategories: Record<string, string> } } {
  const files: Record<string, string> = {
    "brand-logo.png": path.join(WEB, "public/brand/netlet-logo.png"),
    "brand-logo-white.png": path.join(WEB, "public/brand/netlet-logo-white.png"),
    /* NetLet Groceries' header: the same two files with the orange made green,
       on the owner's word. In `src/assets`, since only the apps draw them. */
    "brand-logo-groceries.png": path.join(WEB, "src/assets/groceries/netlet-logo-groceries.png"),
    "brand-logo-groceries-white.png": path.join(WEB, "src/assets/groceries/netlet-logo-groceries-white.png"),
  };
  /* Only a department whose tile art has arrived (`Department.art`) has a
     file to copy, and only one whose subcategories' pictures have
     (`Department.subcategoryArt`) has theirs; the app draws the others'
     icons until they do. */
  const departments: Record<string, string> = {};
  for (const slug of [...DEPARTMENTS.filter(department => department.art).map(department => department.slug), "all"]) {
    const name = `department-${slug}.webp`;
    files[name] = path.join(WEB, `public/departments/${slug}.webp`);
    departments[slug] = name;
  }
  /* Each subcategory's own picture, by `department/slug` — the key the kept
     pictures' list uses, so the app asks both the same way. */
  const subcategories: Record<string, string> = {};
  for (const { department, subcategory } of everySubcategory().filter(({ department }) => subcategoryArtArrived(department))) {
    const name = `subcategory-${department}-${subcategory.slug}.webp`;
    files[name] = path.join(WEB, "public", subcategoryArtPath(department, subcategory.slug));
    subcategories[`${department}/${subcategory.slug}`] = name;
  }
  const heroSlides: string[] = [];
  const street = readdirSync(path.join(WEB, "src/assets/auth")).filter(file => /^welcome\.(webp|png|jpe?g)$/i.test(file)).sort()[0];
  if (street) {
    const name = `hero-street${path.extname(street).toLowerCase()}`;
    files[name] = path.join(WEB, "src/assets/auth", street);
    heroSlides.push(name);
  }
  for (const slide of readdirSync(path.join(WEB, "src/assets/hero")).filter(file => PICTURE.test(file)).sort((left, right) => left.localeCompare(right))) {
    const name = `hero-${slide.toLowerCase().replace(/[^a-z0-9.]+/g, "-")}`;
    files[name] = path.join(WEB, "src/assets/hero", slide);
    heroSlides.push(name);
  }
  return { files, manifest: { logo: "brand-logo.png", footerLogo: "brand-logo-white.png", groceriesLogo: "brand-logo-groceries.png", groceriesLogoWhite: "brand-logo-groceries-white.png", heroSlides, departments, subcategories } };
}

const json = (value: unknown) => `${JSON.stringify(value, null, 2)}\n`;

/** A table's entries sorted by key, so where a key is written does not move it. */
const inKeyOrder = (table: Record<string, string>) =>
  Object.fromEntries(Object.entries(table).sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0)));

/** Each file the app reads, by name, with the text it should hold. */
/** The filter table, one filter to a line: a changed answer is one changed line, and the file stays small enough to read at launch. */
function filtersJson(): string {
  const { fields, pages, unitsAr, larger } = filterTable();
  return `{\n"fields": [\n${fields.map(field => JSON.stringify(field)).join(",\n")}\n],\n"pages": ${JSON.stringify(pages)},\n"unitsAr": ${JSON.stringify(unitsAr)},\n"larger": ${JSON.stringify(larger)}\n}\n`;
}

export function buildResources(): Record<string, string> {
  return {
    "dictionary.json": json({ en: inKeyOrder(en), ar: inKeyOrder(ar) }),
    "plurals.json": json(PLURAL_FORMS),
    "departments.json": json(
      /* Each with its subcategories — the Categories tab's panel. The server
         files the products (`Product.subcategory`); the words travel too, so the
         Categories tab's own search finds a subcategory by what its products are called. */
      /* Every department, Grocery included — the portal files products under
         it — each saying whether the shop shows it (`shop`). */
      DEPARTMENTS.map(({ slug, name, nameAr, position, label, icon, tint, art, subcategoryArt, shop }) => ({
        slug, name, nameAr, position, label, icon, tint, art, subcategoryArt, shop,
        subcategories: subcategoriesOf(slug).map(entry => ({ slug: entry.slug, name: entry.name, nameAr: entry.nameAr, icon: entry.icon, words: [...entry.words, ...(entry.general ?? [])] })),
      })),
    ),
    /* What each subcategory's page filters by, with every answer worded and in order (`Shared/commerce/filterFields.ts`). */
    "filters.json": filtersJson(),
    /* The seasons and the occasions, with the words a store tags a product with and their windows (`Shared/commerce/occasions.ts`). */
    "occasions.json": json(OCCASIONS.map(({ slug, label, tags, window }) => ({ slug, label, tags, window: { calendar: window.calendar, from: window.from, to: window.to } }))),
    "kuwait.json": json({
      governorates: kuwaitDeliveryZones.map(({ id, label, labelAr }) => ({ id, label, labelAr })),
      areas: AREAS,
      partKeys: PART_KEYS,
      requiredParts: REQUIRED_PARTS,
      partMax: PART_MAX,
      /* The words an address line is composed with (`composeAddressLine`). */
      partLabels: { en: PART_LABEL_EN, ar: PART_LABEL_AR },
      /* Where a pin may be, and where the map opens (`Shared/commerce/geo.ts`). */
      bounds: KUWAIT_BOUNDS,
      centre: KUWAIT_CENTRE,
      governorateCentres: GOVERNORATE_CENTRES,
    }),
    "rules.json": json({
      sessionCookie: COOKIE_NAME,
      /* The floor on a password being set — the server's own (`newPassword`). */
      minPasswordLength: MIN_PASSWORD_LENGTH,
      /* The shapes the meter calls easy to guess (`checkPassword`). */
      commonPasswords: COMMON_PASSWORDS,
      maxLineQuantity: MAX_LINE_QUANTITY,
      returnWindowDays: RETURN_WINDOW_DAYS,
      /* The ways a store may take, in the order they are drawn, and whether
         the online ones work at checkout yet (`Shared/commerce/storePayments.ts`). */
      storePayments: { methods: STORE_METHODS, onlineLive: ONLINE_CHECKOUT_LIVE },
      listing: {
        maxTitle: MAX_TITLE,
        maxSku: MAX_SKU,
        maxStock: MAX_STOCK,
        maxDescription: MAX_DESCRIPTION,
        maxPhotos: MAX_PHOTOS,
        warrantyRequiredDepartments: WARRANTY_REQUIRED_DEPARTMENTS,
      },
      media: { maxEdge: MAX_EDGE, minEdge: MIN_EDGE, maxUploadBytes: MAX_UPLOAD_BYTES },
      /* The footer's contact block before the server has answered, and in the demo. */
      contact: NETLET_CONTACT,
      /* What the account's sections hold a form to, and the choices they offer. */
      account: {
        maxAddresses: MAX_ADDRESSES,
        maxAddressLabel: MAX_LABEL,
        maxAddressLine: MAX_LINE,
        maxAddressNotes: MAX_ADDRESS_NOTES,
        notificationKinds: notificationKinds.map(kind => ({
          kind,
          label: notificationLabelKeys[kind],
          enabledByDefault: defaultNotificationPreferences[kind],
        })),
        moneyParams: MONEY_PARAMS,
        supportTopics: SUPPORT_TOPICS,
        maxSupportMessage: MAX_SUPPORT_MESSAGE,
        maxOpenConversations: MAX_OPEN_CONVERSATIONS,
        ratingMax: RATING_MAX,
        maxReviewTitle: MAX_REVIEW_TITLE,
        maxReviewBody: MAX_REVIEW_BODY,
        maxReviewPhotos: MAX_REVIEW_PHOTOS,
        reviewPage: REVIEW_PAGE,
        profilePhotoEdge: PROFILE_PHOTO_EDGE,
        maxProfilePhotoBytes: MAX_PROFILE_PHOTO_BYTES,
        productLinkDays: PRODUCT_LINK_DAYS,
        minAffiliatePayoutFils: Number(MIN_AFFILIATE_PAYOUT_FILS),
        minCashOutPoints: MIN_CASH_OUT_POINTS,
        maxLists: MAX_LISTS_PER_SHOPPER,
        maxListItems: MAX_ITEMS_PER_LIST,
        claimHoldDays: CLAIM_HOLD_DAYS,
        giverNameMax: GIVER_NAME_MAX,
        askWindowDays: ASK_WINDOW_DAYS,
        offerWindowDays: OFFER_WINDOW_DAYS,
        maxOfferNote: MAX_OFFER_NOTE,
        cartInterestDays: CART_INTEREST_DAYS,
        subscriptionIntervals: SUBSCRIPTION_INTERVALS,
        /* Auto purchase (`autoPurchase.ts`): the repeats offered and the limits the form holds to. */
        autoRepeats: AUTO_REPEATS,
        maxAutoQuantity: MAX_AUTO_QUANTITY,
        maxAutoAheadDays: MAX_AUTO_AHEAD_DAYS,
        autoNameMax: AUTO_NAME_MAX,
        /* What a shopper is told, in the five groups the settings draw (`noticeCategories.ts`). */
        noticeCategories: NOTICE_CATEGORIES.map(category => ({
          id: category.id,
          title: category.title,
          body: category.body,
          preference: category.preference,
        })),
        /* What the Profile tab's own search finds (`accountSearch.ts`): each place by its dictionary keys. */
        accountPlaces: ACCOUNT_PLACES.map(({ id, label, within, words, needs }) => ({ id, label, within, words, needs })),
      },
      orders: {
        returnKinds: RETURN_KINDS,
        returnReasons: RETURN_REASONS,
        openReturnStatuses: OPEN_RETURN_STATUSES,
        maxReturnNote: MAX_RETURN_NOTE,
        ratingWindowDays: DELIVERY_RATING_WINDOW_DAYS,
        maxDeliveryComment: MAX_DELIVERY_COMMENT,
        claimWindowDays: CLAIM_WINDOW_DAYS,
        maxClaimDescription: MAX_CLAIM_DESCRIPTION,
        filsPerPoint: Number(FILS_PER_POINT),
        /* My orders' chips and its period menu (`orderFilters.ts`): the server
           filters, the app only sends one of these. */
        filterTabs: ORDER_TABS,
        filterPeriods: ORDER_PERIODS,
        /* The filter page's statuses, its date choices and its two lists (the owner's). */
        filterStatuses: ORDER_STATUSES,
        filterDates: ORDER_DATE_CHOICES,
        filterLists: ORDER_LISTS,
        searchMax: ORDER_SEARCH_MAX,
        filterSorts: ORDER_SORTS,
        filterPayments: ORDER_PAYMENTS,
        filterTotals: ORDER_TOTALS,
        totalBands: ORDER_TOTAL_BANDS,
      },
      ai: {
        chatPath: GATEWAY_ROUTES.chat,
        maxChatTurns: MAX_CHAT_TURNS,
        maxChatText: MAX_CHAT_TEXT,
        maxQuestion: MAX_QUESTION,
        maxBriefDescription: MAX_BRIEF_DESCRIPTION,
        maxSpecRows: MAX_SPEC_ROWS,
        maxSuggestions: MAX_SUGGESTIONS,
        departmentQuestions: DEPARTMENT_QUESTIONS,
        photoMaxEdge: PHOTO_MAX_EDGE,
        maxPhotoChars: MAX_PHOTO_CHARS,
        catalogPath: GATEWAY_ROUTES.catalog,
        maxNotes: MAX_NOTES,
        maxDraftImages: MAX_IMAGES,
      },
      /* "Your profile"'s details (`Shared/commerce/profileDetails.ts`): the
         limits of a name and a birthday. */
      profile: {
        namePartMax: NAME_PART_MAX,
        earliestBirthday: EARLIEST_BIRTHDAY,
      },
      /* My Profile's country, and the order page's after-sales centre: the
         warranty form's limits and "Get help with this order"'s
         (`country.ts`, `warranty.ts`, `orderHelp.ts`). */
      afterSales: {
        countries: SHOP_COUNTRIES,
        homeCountry: HOME_COUNTRY,
        warranty: {
          minProblem: MIN_WARRANTY_PROBLEM,
          maxProblem: MAX_WARRANTY_PROBLEM,
          maxResponse: MAX_WARRANTY_RESPONSE,
          maxPhotos: MAX_WARRANTY_PHOTOS,
          remedies: WARRANTY_REMEDIES,
        },
        help: {
          maxQuestion: MAX_ORDER_HELP_QUESTION,
          turns: ORDER_HELP_TURNS,
          starters: ORDER_HELP_STARTERS,
          actions: ORDER_HELP_ACTIONS,
          /* The help centre's issues, and the ones about one item (`selfService.ts`). */
          issues: HELP_ISSUES,
          itemIssues: ITEM_ISSUES,
        },
      },
    }),
    /* `rankBySearch`'s folding and synonyms, for a search the app answers
       from what it holds — a store's own shelf — by the shop's one rule. */
    "search.json": json({ foldFrom: FOLD_FROM, foldTo: FOLD_TO, foldMarks: FOLD_MARKS, maxQueryWords: MAX_QUERY_WORDS, maxTerm: MAX_SEARCH_TERM, synonymGroups: SYNONYM_GROUPS }),
    // The display currencies and the reference rates (`Shared/commerce/currency.ts`).
    "currency.json": json({ currencies: DISPLAY_CURRENCIES, rates: REFERENCE_RATES, asOf: RATES_AS_OF, minorDigits: Object.fromEntries(DISPLAY_CURRENCIES.map(code => [code, minorDigits(code)])) }),
    "assets.json": json(buildAssets().manifest),
    /* The tab bar's five icons, the web's own paths (`content/tabIcons.ts`). */
    "tabIcons.json": json({ strokeWidth: TAB_ICON_STROKE, size: TAB_ICON_SIZE, icons: TAB_ICONS }),
    /* Visa, Mastercard and American Express by their own marks
       (`content/paymentMarks.ts`), for "Add a payment method". */
    "paymentMarks.json": json(PAYMENT_MARKS),
    /* The seller's mini tutorials (`sellerTutorials.ts`): the scenes and the
       clock's two numbers, so the app plays the steps the website plays. */
    "sellerTutorials.json": json({ motionLimit: MOTION_LIMIT_MS, settle: SETTLE_MS, tutorials: SELLER_TUTORIALS }),
    "content.json": json(buildContent()),
    /* The portal's menu and the permission model it is filtered by
       (`can`), so the app's portal offers the pages the web's does. */
    "portal.json": json({ menu: ADMIN_MENU, ranks: RANK, needs: NEEDS, adminOnly: ADMIN_ONLY, courier: COURIER_CAPABILITIES,
      /* What an administrator may grant one account on its own (3.3.9). */
      grantable: GRANTABLE,
      /* NetLet's team: what each area opens, and the ready-made roles. */
      team: { areas: TEAM_AREAS, capabilities: AREA_CAPABILITIES, ready: READY_ROLE_AREAS, readyOrder: READY_ROLES,
        nameMax: ROLE_NAME_MAX, maxRoles: MAX_TEAM_ROLES, memberNameMax: TEAM_MEMBER_NAME_MAX },
      bulk: { actions: BULK_ACTIONS, limit: BULK_LIMIT, minPercent: MIN_PERCENT, maxPercent: MAX_PERCENT, maxRestock: MAX_RESTOCK, maxBrand: BRAND_MAX },
      /* A store's answer to a set another store made with its products (3.3.11). */
      bundles: { noteMax: BUNDLE_NOTE_MAX },
      /* The kinds of act the audit trail is narrowed by (`auditAreaOf`). */
      auditAreas: AUDIT_AREAS,
      /* The orders the products list can be read in (`PRODUCT_SORTS`), the first its default. */
      productSorts: PRODUCT_SORTS,
      /* The portal's search (`portalSearch.ts`): what it finds, what each kind's
         desk asks of whoever searches it, and how much has to be typed. */
      search: { kinds: PORTAL_SEARCH_KINDS, needs: PORTAL_SEARCH_NEEDS, minimum: PORTAL_SEARCH_MIN, maximum: PORTAL_SEARCH_MAX },
      /* How many requests the returns desk reads at once, which it says when reached. */
      returnDeskPage: RETURN_DESK_PAGE,
      warrantyDeskPage: WARRANTY_DESK_PAGE,
      /* How many claims the damage desk reads at once, which it says when reached. */
      claimPage: CLAIM_PAGE,
      /* Where a line may move next (`nextStates`), so the desk offers only the
         moves the server would take; and the payout schedule's own days. */
      fulfilment: Object.fromEntries(FULFILMENT_STATES.map(state => [state, nextStates(state)])),
      settlement: { cod: SETTLEMENT_DAYS.cod.min, cardMin: SETTLEMENT_DAYS.card.min, cardMax: SETTLEMENT_DAYS.card.max },
      maxBankReference: MAX_BANK_REFERENCE,
      payoutHoldHours: PAYOUT_HOLD_HOURS,
      /* The product editor's vocabulary: each department's specification
         rows, how units relate, the stock reasons, the size classes and the
         vehicle each needs, the delivery bands, the add-on kinds with the warranty
         plans' lengths and the ceilings, and the size
         chart's measures with their bounds. */
      editor: {
        attributeSchema: ATTRIBUTE_SCHEMA, subcategorySchema: SUBCATEGORY_FIELDS, sellUnits: SELL_UNITS, basePerUnit: BASE_PER_UNIT, dimensionOf: DIMENSION_OF,
        canonical: CANONICAL, stockReasons: STOCK_REASONS, sizeClasses: SIZE_CLASSES, vehicleByClass: BY_CLASS,
        deliverySpeeds: DELIVERY_SPEEDS, addonKinds: ADDON_KINDS, warrantyMonths: WARRANTY_MONTHS, maxAddons: MAX_ADDONS, addonNameMax: ADDON_NAME_MAX, optionNameMax: OPTION_NAME_MAX, optionValueMax: OPTION_VALUE_MAX,
        measures: MEASURES, measureBounds: MEASURE_BOUNDS, maxSizes: MAX_SIZES, maxSizeLabel: MAX_SIZE_LABEL,
      },
      /* The spreadsheet import's columns, its department words and its
         template; NetLet's warehouse limits; and the placements' rates,
         room and banner shape. */
      upload: { columns: COLUMNS, departmentWords: DEPARTMENT_WORDS, limit: BULK_UPLOAD_LIMIT, limits: BULK_LIMITS, categoriseBatch: MAX_CATEGORISE_ROWS, template: templateCsv() },
      inbound: { maxLines: MAX_INBOUND_LINES, maxUnits: MAX_INBOUND_UNITS },
      maxClaimResponse: MAX_CLAIM_RESPONSE,
      ads: {
        slots: AD_SLOTS, rates: AD_RATES, capacity: AD_CAPACITY, maxDays: MAX_AD_DAYS, maxLeadDays: MAX_AD_LEAD_DAYS,
        headlineMax: BANNER_HEADLINE_MAX, noteMax: BANNER_NOTE_MAX, bannerAspect: BANNER_ASPECT, bannerMinWidth: BANNER_MIN_WIDTH, bannerMaxWidth: BANNER_MAX_WIDTH,
      },
      /* The home page's banner (`homeBanner.ts`): how many pictures, their
         shape and size, and how long a link and a name may be. */
      homeBanner: {
        max: MAX_HOME_BANNERS, aspect: HOME_BANNER_ASPECT, maxWidth: HOME_BANNER_MAX_WIDTH, minWidth: HOME_BANNER_MIN_WIDTH,
        linkMax: HOME_BANNER_LINK_MAX, nameMax: HOME_BANNER_NAME_MAX, defaultLink: HOME_BANNER_DEFAULT_LINK,
        host: HOME_BANNER_HOST, linkTypedMax: HOME_BANNER_LINK_TYPED_MAX,
      },
      /* Sponsored products (`sponsorRequests.ts`): the words' lengths, the
         highest day rate and how long a store is given to pay. */
      sponsor: { noteMax: SPONSOR_NOTE_MAX, referenceMax: SPONSOR_REFERENCE_MAX, maxRate: SPONSOR_MAX_RATE, payWithinDays: PAY_WITHIN_DAYS },
      /* The badges a person awards, and the floors the measured ones are
         earned by, which a store's page says in words. */
      badges: {
        awarded: AWARDED_BADGES, highRatingFloor: HIGH_RATING_FLOOR, highRatingMinReviews: HIGH_RATING_MIN_REVIEWS,
        fastShare: FAST_SHIPPING_SHARE, fastHours: FAST_SHIPPING_HOURS, fastWindowDays: FAST_SHIPPING_WINDOW_DAYS,
        fastMinDeliveries: FAST_SHIPPING_MIN_DELIVERIES,
      },
      /* The money desks' limits: an affiliate's highest rate, how long a
         membership may be granted for, and the kinds of discount code. */
      money: {
        maxAffiliatePercent: MAX_AFFILIATE_PERCENT, maxGrantMonths: MAX_GRANT_MONTHS, maxGrantNote: MAX_GRANT_NOTE,
        voucherKinds: VOUCHER_KINDS,
      },
      /* The guide editor's lengths (`guides.ts`), which the router refuses past. */
      guides: {
        titleMax: GUIDE_TITLE_MAX, summaryMax: GUIDE_SUMMARY_MAX, stepTitleMax: STEP_TITLE_MAX, stepBodyMax: STEP_BODY_MAX,
        maxSteps: MAX_GUIDE_STEPS, topicMax: GUIDE_TOPIC_MAX,
      },
      /* The occasions desk's limits (`occasionDesk.ts`), which the server refuses past. */
      occasions: {
        titleMax: OCCASION_TITLE_MAX, slugMax: OCCASION_SLUG_MAX, maxProducts: MAX_OCCASION_PRODUCTS, maxDays: MAX_OCCASION_DAYS,
      } }),
  };
}

/**
 * The pages that are words: the help page's answers, the three legal
 * documents and the seller application's rules — message keys and the
 * figures their sentences are drawn with, never the sentences themselves,
 * so the app's terms cannot quote a rate or a window the code does not use.
 */
export function buildContent() {
  return {
    help: { groups: HELP_GROUPS, maxQuestion: MAX_HELP_QUESTION },
    legal: {
      updated: LEGAL_UPDATED,
      /* What `pages/Legal.tsx` draws every sentence with. */
      figures: {
        days: RETURN_WINDOW_DAYS,
        commission: Number(DEFAULT_COMMISSION_PERCENT),
        codDays: SETTLEMENT_DAYS.cod.min,
        askDays: ASK_WINDOW_DAYS,
        offerDays: OFFER_WINDOW_DAYS,
        version: AGREEMENT_VERSION,
      },
      documents: {
        terms: { title: "terms.title", intro: "terms.intro", plain: "terms.introPlain", sections: TERMS },
        privacy: { title: "privacy.title", intro: "privacy.intro", plain: "privacy.introPlain", sections: PRIVACY },
        sellers: { title: "sellerTerms.title", intro: "sellerTerms.intro", plain: "sellerTerms.introPlain", sections: SELLER_TERMS },
      },
    },
    selling: {
      agreementVersion: AGREEMENT_VERSION,
      defaultCommission: DEFAULT_COMMISSION_PERCENT,
      maxCommissionNote: MAX_COMMISSION_NOTE,
      documentKinds: DOCUMENT_KINDS,
      documentTypes: DOCUMENT_TYPES,
      maxDocumentBytes: MAX_DOCUMENT_BYTES,
      /* A store's own documents (`Shared/inventory/storeDocuments.ts`): the
         kinds in the form's order with each one's name, and a name's width.
         A file is held to the application documents' types and size above. */
      storeDocuments: {
        kinds: STORE_DOCUMENT_KINDS.map(kind => ({ kind, label: STORE_DOCUMENT_KIND_LABEL[kind] })),
        titleMax: STORE_DOCUMENT_TITLE_MAX,
      },
      /* A product's catalogues (`Shared/inventory/productCatalogues.ts`): the
         largest file, the part a file is sent and read in, the largest handed
         over whole, how many a product carries, and the words' widths. */
      catalogues: {
        maxBytes: MAX_CATALOGUE_BYTES,
        partBytes: CATALOGUE_PART_BYTES,
        directBytes: CATALOGUE_DIRECT_BYTES,
        perProduct: MAX_CATALOGUES_PER_PRODUCT,
        titleMax: CATALOGUE_TITLE_MAX,
        noteMax: CATALOGUE_NOTE_MAX,
      },
    },
  };
}

/** The names of committed files that differ from what would be written. */
/**
 * The words the home screen widgets say themselves — the deals widget's
 * heading and its empty state, the order widget's lines when it has no order
 * to show — in both languages: every key the extension's own Swift names, so
 * a word the extension says is in its copy by construction, and nothing it
 * does not say is. An extension carries no copy of the whole dictionary.
 */
export function widgetKeys(): string[] {
  const dir = path.resolve(import.meta.dirname, "../NetLetWidgets");
  const keys = new Set<string>();
  for (const name of readdirSync(dir).filter((file) => file.endsWith(".swift"))) {
    const text = readFileSync(path.join(dir, name), "utf-8");
    for (const [, key] of text.matchAll(/"([a-z][A-Za-z]*(?:\.[A-Za-z_]+)+)"/g)) if (key in en) keys.add(key);
  }
  return [...keys].sort();
}

export function buildWidgetResources(): Record<string, string> {
  const keys = widgetKeys();
  const pick = (table: Record<string, string>) => inKeyOrder(Object.fromEntries(keys.map((key) => [key, table[key]])));
  return { "widgetWords.json": json({ en: pick(en), ar: pick(ar) }) };
}

export function staleResources(): string[] {
  const texts = Object.entries(buildResources())
    .filter(([name, text]) => {
      try {
        return readFileSync(path.join(OUT_DIR, name), "utf-8") !== text;
      } catch {
        return true;
      }
    })
    .map(([name]) => name);
  const widgetTexts = Object.entries(buildWidgetResources())
    .filter(([name, text]) => {
      try {
        return readFileSync(path.join(WIDGET_DIR, name), "utf-8") !== text;
      } catch {
        return true;
      }
    })
    .map(([name]) => `NetLetWidgets/Generated/${name}`);
  const { files } = buildAssets();
  const pictures = Object.entries(files)
    .filter(([name, source]) => {
      try {
        return !readFileSync(path.join(ASSET_DIR, name)).equals(readFileSync(source));
      } catch {
        return true;
      }
    })
    .map(([name]) => `Web/${name}`);
  /* A picture the web no longer has is one the app should not keep drawing. */
  const leftover = listed(ASSET_DIR).filter(name => !(name in files)).map(name => `Web/${name} (no longer on the web)`);
  const permissions = Object.entries(buildPermissionStrings())
    .filter(([name, text]) => {
      try {
        return readFileSync(path.join(RESOURCES, name), "utf-8") !== text;
      } catch {
        return true;
      }
    })
    .map(([name]) => name);
  return [...texts, ...widgetTexts, ...pictures, ...leftover, ...permissions, ...plistPermissionsStale()];
}

function listed(dir: string): string[] {
  try {
    return readdirSync(dir).filter(name => !name.startsWith("."));
  } catch {
    return [];
  }
}

function writeAssets() {
  const { files } = buildAssets();
  mkdirSync(ASSET_DIR, { recursive: true });
  for (const name of listed(ASSET_DIR)) if (!(name in files)) rmSync(path.join(ASSET_DIR, name));
  for (const [name, source] of Object.entries(files)) writeFileSync(path.join(ASSET_DIR, name), readFileSync(source));
}

if (process.argv[1] && path.resolve(process.argv[1]) === path.resolve(import.meta.filename)) {
  if (process.argv.includes("--check")) {
    const stale = staleResources();
    if (stale.length) {
      console.error(`Stale iOS resources: ${stale.join(", ")} — run \`pnpm ios:resources\`.`);
      process.exit(1);
    }
  } else {
    mkdirSync(OUT_DIR, { recursive: true });
    for (const [name, text] of Object.entries(buildResources())) writeFileSync(path.join(OUT_DIR, name), text);
    mkdirSync(WIDGET_DIR, { recursive: true });
    for (const [name, text] of Object.entries(buildWidgetResources())) writeFileSync(path.join(WIDGET_DIR, name), text);
    writeAssets();
    for (const [name, text] of Object.entries(buildPermissionStrings())) {
      mkdirSync(path.dirname(path.join(RESOURCES, name)), { recursive: true });
      writeFileSync(path.join(RESOURCES, name), text);
    }
    for (const stale of plistPermissionsStale()) console.warn(`${stale} should say the dictionary's English — edit it by hand.`);
    console.log(`Wrote ${Object.keys(buildResources()).length} files to ${path.relative(process.cwd(), OUT_DIR)} and ${Object.keys(buildAssets().files).length} pictures to ${path.relative(process.cwd(), ASSET_DIR)}`);
  }
}
