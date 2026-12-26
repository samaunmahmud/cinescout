// Mirrors the backend DTOs in com.cinescout.dto. Timestamps are ISO-8601 strings.

export type UserRole = 'USER' | 'ADMIN'

/** One page of a list. `page` is zero-based; a page past the end is empty but still has the totals. */
export interface Page<T> {
  items: T[]
  page: number
  size: number
  totalItems: number
  /** 0 when the list is empty. */
  totalPages: number
}

export interface User {
  id: string
  email: string
  displayName: string
  role: UserRole
  createdAt: string
}

export interface RegisterRequest {
  email: string
  password: string
  displayName: string
}

export interface LoginRequest {
  email: string
  password: string
}

export interface ChangePasswordRequest {
  currentPassword: string
  newPassword: string
}

export type ProjectStatus = 'ACTIVE' | 'ARCHIVED'

export interface Project {
  id: string
  title: string
  description: string | null
  locationArea: string | null
  status: ProjectStatus
  sceneCount: number
  /** Scenes with a confirmed location. */
  confirmedSceneCount: number
  /** A picture of one of its venues (a confirmed one first), for its poster; null while none has one. */
  posterImageUrl: string | null
  /** The user's role on the project: what they may do there. */
  role: ProjectRole
  /** Sent emails left unanswered too long, waiting on a follow-up. */
  followUpCount: number
  createdAt: string
  updatedAt: string
  /** The people on it, the owner first, for avatars (at most 6). */
  crew?: string[]
}

/** What a member may do, weakest first: VIEWER reads, EDITOR changes the work, OWNER also runs the project and its crew. */
export type ProjectRole = 'VIEWER' | 'EDITOR' | 'OWNER'

export interface Member {
  userId: string
  displayName: string
  email: string
  role: ProjectRole
  joinedAt: string
}

export interface Invite {
  id: string
  email: string
  role: ProjectRole
  createdAt: string
  expiresAt: string
  /** The link's secret: only in the answer that made the invite. */
  token: string | null
}

export interface Crew {
  members: Member[]
  /** Open invites; only the owner sees them. */
  invites: Invite[]
}

/** Adding someone: an account that exists joins (`member`); anyone else gets an invite to pass on (`invite`). */
export interface AddMemberResult {
  member: Member | null
  invite: Invite | null
}

export interface InvitePreview {
  projectId: string
  projectTitle: string
  invitedBy: string | null
  email: string
  role: ProjectRole
  expiresAt: string
  state: 'OPEN' | 'ACCEPTED' | 'EXPIRED'
}

export interface CreateProjectRequest {
  title: string
  description?: string | null
  locationArea?: string | null
}

/** Full replacement: a null description or location area clears it. */
export interface UpdateProjectRequest {
  title: string
  description: string | null
  locationArea: string | null
  status: ProjectStatus
}

export type ParseStatus = 'PENDING' | 'PARSED' | 'FAILED'

export type AcousticSensitivity = 'LOW' | 'MEDIUM' | 'HIGH'

/** The physical filming requirements the AI extracts from a scene's script. */
export interface SceneRequirements {
  settingType: string
  visualMood: string | null
  lightingNeeds: string | null
  timeOfDay: string | null
  acousticSensitivity: AcousticSensitivity | null
  estimatedCastAndCrewSize: number | null
}

/** A project's shoot as a calendar: the scenes by the day their shoot starts, and where each will be shot. */
/**
 * Whether the schedule survives its own weather: a climatology, not a forecast. What those weeks
 * at those places are usually like, which is useful in pre-production and worthless the week
 * before.
 */
/**
 * How much rest the schedule leaves between one day's wrap and the next day's call.
 *
 * The hours are on the call sheet weeks before anybody works them, so a schedule that cannot be
 * worked safely is visible in advance rather than noticed on the night.
 */
export interface Rest {
  /** Every shoot day with its length, longest first. */
  days: RestDay[];
  /** Every gap between consecutive shoot days, shortest first. */
  rests: RestGap[];
  /** Runs of consecutive long days, which is the pattern rather than any single shift. */
  runs: RestRun[];
  overTwelve: number;
  overFourteen: number;
  /** Turnarounds under the ten hours collective agreements provide. */
  breaches: number;
  /** Turnarounds that clear ten on paper and not once the overnight move is counted. */
  travelBreaks: number;
  movesKnown: number;
  /** Overnight moves with no route on record, left out rather than guessed at. */
  movesUnknown: number;
  summary: string;
  limitation: string;
}

export interface RestDay {
  date: string;
  venue: string | null;
  call: string;
  wrap: string;
  /** The day's length as a call sheet reads it, e.g. "15h 30m". */
  hours: string;
  minutes: number;
  /** True when the wrap is the next morning: a night shoot, or a Friday into Saturday. */
  overnight: boolean;
  overTwelve: boolean;
  overFourteen: boolean;
}

export interface RestGap {
  fromDate: string;
  toDate: string;
  /** Wrap to call, which is what an agreement measures. */
  onPaper: string;
  onPaperMinutes: number;
  /** The same less the overnight move, or null when no route is on record. */
  afterMove: string | null;
  afterMoveMinutes: number | null;
  moveTaken: string | null;
  fromVenue: string | null;
  toVenue: string | null;
  breachesFloor: boolean;
  underTwelve: boolean;
  travelBreaks: boolean;
}

export interface RestRun {
  from: string;
  to: string;
  days: number;
  longest: string;
}

export interface ScheduleRisk {
  shootDays: number;
  /** How many of them the weather can stop. */
  exteriorDays: number;
  /** How many of those have a cover set, so a washout costs nothing. */
  coveredDays: number;
  /** Days counted as exterior only because the setting could not be read. */
  assumedExterior: number;
  contingencyDays: number;
  /** Days you would expect to lose, on the record. */
  expectedLost: number;
  /** The chance of needing more than the contingency allows, 0 to 1. */
  overrunChance: number;
  /** Contingency days that would make it safe four times in five. */
  needForEighty: number;
  /** And nineteen in twenty. */
  needForNinety: number;
  /** The chance of losing exactly 0, 1, 2 ... days. */
  distribution: number[];
  riskiest: ScheduleRiskDay[];
  /** Of those, the ones with no cover set yet. */
  worthCovering: ScheduleRiskDay[];
  /** Days whose record is too short to put a figure on. */
  thinEvidence: ScheduleRiskDay[];
  summary: string;
  attribution: string;
}

export interface ShootOrderOptions {
  /** Days whose work must stay where it is, as ISO dates. */
  keep: string[]
  /** Finish a venue before going anywhere else. */
  venuesTogether: boolean
  /** Whether somebody held across days off is paid for those too. */
  payDaysOff: boolean
}

/** What one of the cast is paid a day, and when they can work; null for what has not been said. */
export interface CastTerms {
  name: string
  dayRate: number | null
  availableFrom: string | null
  availableUntil: string | null
}

export interface SceneMove {
  sceneId: string
  /** The dates the scene is expected to have now. */
  from: { start: string | null; end: string | null }
  to: { start: string | null; end: string | null }
}

/** The order to shoot in that keeps the cast waiting least, beside the order the schedule has now. */
export interface ShootOrder {
  /**
   * BEST: proven, no allowed order costs less. FOUND: the best found on a shoot too long to be sure. NO_ORDER: proven,
   * the rules leave none. UNKNOWN: too long to be sure, and today's order breaks a rule, so there was nothing to start from.
   */
  status: 'BEST' | 'FOUND' | 'NO_ORDER' | 'UNKNOWN' | 'TOO_BIG' | 'NOTHING_TO_ORDER'
  /** Money once everybody who could be kept waiting has a day rate; days of waiting until then. */
  measure: 'MONEY' | 'DAYS'
  currency: string
  costNow: number
  /** Null when there is no order. */
  costThen: number | null
  /** What no allowed order can go below. */
  floor: number
  /** The cheapest there is if the unit may leave a venue and come back; null when not asked, impossible or not known. */
  costApart: number | null
  /** The rules today's order breaks, in plain English. */
  brokenNow: string[]
  days: ShootOrderDay[]
  cast: ShootOrderPerson[]
  /** What to send back to take the order; empty when nothing should move. */
  moves: SceneMove[]
  /** Shoot days with no call or wrap, so the rest around them was not checked. */
  daysWithoutTimes: number
}

export interface ShootOrderDay {
  date: string
  scenes: { id: string; sceneNumber: number | null; title: string }[]
  cast: string[]
  /** The day whose work the order puts on this date; the date itself when it stays. */
  takesFrom: string
  /** Why the day's work was left where it is; null when it was free to move. */
  fixed: 'KEPT' | 'VENUE_BOOKED' | null
}

export interface ShootOrderPerson extends CastTerms {
  works: number
  waitsNow: number
  waitsThen: number
  /** False for somebody with one day, whom no order can keep waiting. */
  mayWait: boolean
}

export interface ScheduleRiskDay {
  date: string;
  venue: string | null;
  setting: string | null;
  covered: boolean;
  /** The share of comparable days in the record that were unworkable; null when unknown. */
  washoutPercent: number | null;
  low: number | null;
  /** A wide gap to `low` means a short record, not a volatile place. */
  high: number | null;
  years: number;
  /** True when counted as exterior only because the setting could not be read. */
  assumed: boolean;
  why: string | null;
}

export interface Schedule {
  /** Earliest first; each day's scenes in script order. */
  days: { date: string; scenes: ScheduledScene[] }[]
  /** Scenes without shoot dates, in script order. */
  unscheduled: ScheduledScene[]
  /** What stands in the way, by date, problems first; always empty on a shared call sheet. */
  conflicts: ScheduleConflict[]
}

export type ConflictKind = 'UNAVAILABLE' | 'HOLD_EXPIRES' | 'DOUBLE_BOOKED' | 'PERMIT_LEAD_TIME'

export interface ScheduleConflict {
  kind: ConflictKind
  /** True when it must be sorted out; false for a warning (two scenes at one venue at once). */
  problem: boolean
  date: string
  sceneIds: string[]
  locationId: string
  venueName: string
  /** The conflict in plain English. */
  message: string
}

/** Who to ask about filming at a venue in a public place, and how far ahead. */
export interface PermitGuidance {
  /** FOUND: a listed office; FALLBACK: the UK but no listed area; the rest say why there is no office. */
  status: 'FOUND' | 'FALLBACK' | 'OUTSIDE_COVERAGE' | 'NEEDS_POSITION' | 'LOOKUP_FAILED'
  /** Whether the venue is marked as a public space. */
  applies: boolean
  /** The local authority area of the venue's position, as the map names it. */
  areaName: string | null
  office: PermitOffice | null
  /** When the guide's data was last checked (ISO date). */
  lastReviewed: string
  sources: { name: string; url: string }[]
  /** Where to correct the guide's data. */
  editUrl: string | null
}

export interface PermitOffice {
  area: string
  name: string
  contactUrl: string
  /** Working days ahead to apply, for the scene's crew size; null when not known. */
  leadTimeWorkingDays: number | null
  /** The source's own wording. */
  leadTimeText: string | null
  note: string | null
  checklist: string[]
  /** False for the fallback, "the local council". */
  listed: boolean
}

/** One version of a venue's location release (a PDF template). */
/** What the letter to a venue's neighbours says that CineScout does not know; null leaves it worded round. */
export interface ResidentsLetterRequest {
  productionCompany: string | null
  /** Who neighbours can call; the user's own name when null. */
  contactName: string | null
  contactPhone: string | null
  contactEmail: string | null
  /** How the production will park; a plain promise to park legally when null. */
  parking: string | null
  /** Anything else neighbours should know. */
  note: string | null
}

export interface Agreement {
  id: string
  locationId: string
  version: number
  sizeBytes: number
  createdByName: string | null
  createdAt: string
}

/** How far booking a venue for a day has got, or that it cannot be had. */
export type AvailabilityState = 'PENCILLED' | 'HELD' | 'CONFIRMED' | 'UNAVAILABLE'

export interface Availability {
  id: string
  locationId: string
  /** ISO date. */
  day: string
  state: AvailabilityState
  /** When a pencil or hold lapses; null for none. */
  holdExpiresOn: string | null
  note: string | null
  setByName: string | null
  updatedAt: string
}

/** Sets a venue's state on `from`, or on every day from `from` to `to` (at most 62 days). */
export interface AvailabilityRequest {
  from: string
  to: string | null
  state: AvailabilityState
  holdExpiresOn: string | null
  note: string | null
}

export interface ScheduledVenue {
  id: string
  name: string
  address: string | null
  latitude: number | null
  longitude: number | null
  /** Who to call there on the day, when the user has recorded it. */
  contactName: string | null
  contactPhone: string | null
  /** The light and weather there on the scene's day; null until the venue's logistics cover that day. */
  day: DayConditions | null
  /** The venue's state on the scene's (first) day; null when not recorded, and on a shared call sheet. */
  booking: { state: AvailabilityState; holdExpiresOn: string | null } | null
}

/** One day at a venue, as a call sheet gives it; times are the venue's own clock ("07:04"). */
export interface DayConditions {
  sunrise: string | null
  sunset: string | null
  weather: string | null
  temperatureMinC: number | null
  temperatureMaxC: number | null
  /** What the weather means for the shoot ("Rain likely: plan cover ..."). */
  warnings: string[]
  /** The sun at the start, middle and end of the scene's time ("Sun from SW (225°), 18° high at 16:00"). */
  sun: { time: string | null; azimuth: number | null; elevation: number | null; compass: string | null; text: string | null }[]
}

export interface ScheduledScene {
  id: string
  sceneNumber: number | null
  title: string
  shootDateStart: string | null
  shootDateEnd: string | null
  /** When the crew is called and the scene wraps on its days ("07:30:00"); a wrap at or before the call is the next morning. */
  callTime: string | null
  wrapTime: string | null
  /** Null until the scene has been analysed. */
  settingType: string | null
  timeOfDay: string | null
  /** The speaking parts, from the script. */
  characters: string[]
  /** How long the scene runs on the page, in eighths (at least 1). */
  pageEighths: number
  /** The scene's confirmed locations; empty while none is confirmed. */
  venues: ScheduledVenue[]
  /** How many candidate locations the scene has in all. */
  candidates: number
  /** The scene's backup venues, in the order they were added; one since confirmed is left out. */
  covers: ScheduledCover[]
}

/** A backup venue for a scheduled scene, with who to call there. */
export interface ScheduledCover {
  /** The cover set's id. */
  id: string
  locationId: string
  name: string
  address: string | null
  contactName: string | null
  contactPhone: string | null
  /** When to switch to it ("if rain > 60%"); null when not given. */
  trigger: string | null
}

/** A cover set: one of the scene's candidates kept as its backup venue. */
export interface CoverSet {
  id: string
  sceneId: string
  locationId: string
  venueName: string
  address: string | null
  status: LocationStatus
  trigger: string | null
  /** Null once that account is gone. */
  addedByName: string | null
  createdAt: string
}

/** What one run over a project's confirmed venues without logistics did. */
export interface BatchLogisticsResult {
  updated: number
  /** Venues that could not be worked out, e.g. not found on the map. */
  failed: number
  /** Confirmed venues still without logistics, the failed ones included. */
  remaining: number
}

/** What one run over a project's unanalysed scenes did. */
export interface BatchParseResult {
  parsed: number
  /** Scenes the AI could not make sense of; they are marked FAILED. */
  failed: number
  /** Scenes still waiting: a run takes a limited number. Run again to go on. */
  remaining: number
}

/** The scenes found in a pasted script: what an import would add (a preview) or has added. */
export interface ScriptImport {
  /** In script order. */
  scenes: ImportedScene[]
  /** False when the scenes were numbered on from the project's last scene instead of as the script numbers them. */
  scriptNumbersKept: boolean
}

export interface ImportedScene {
  /** Null in a preview. */
  id: string | null
  sceneNumber: number | null
  title: string
  characters: number
  /** The scene was longer than a scene may be and its end was cut off. */
  truncated: boolean
}

export interface Scene {
  id: string
  projectId: string
  sceneNumber: number | null
  title: string
  sourceText: string
  /** ISO dates (yyyy-mm-dd). */
  shootDateStart: string | null
  shootDateEnd: string | null
  /** When the crew is called and the scene wraps on its days ("07:30:00"); null when not set. */
  callTime: string | null
  wrapTime: string | null
  parseStatus: ParseStatus
  /** Null until the scene has been parsed. */
  requirements: SceneRequirements | null
  /** The speaking parts, read from the script's format, in the order they first speak. */
  characters: string[]
  parsedAt: string | null
  createdAt: string
  updatedAt: string
}

/** Creates a scene, or fully replaces one (PUT): nulls clear the optional fields. */
export interface SceneRequest {
  sceneNumber: number | null
  title: string
  sourceText: string
  shootDateStart: string | null
  shootDateEnd: string | null
}

export type LocationStatus = 'SUGGESTED' | 'SHORTLISTED' | 'REJECTED' | 'CONTACTED' | 'CONFIRMED'

/** How hard the venue is likely to be to book: a public space, a business, or a private home or property. */
export type BookingFriction = 'PUBLIC' | 'COMMERCIAL' | 'PRIVATE'

/** A candidate venue for a scene, found by scouting (with an AI assessment) or added by hand (without one). */
export interface Location {
  id: string
  sceneId: string
  name: string
  address: string | null
  latitude: number | null
  longitude: number | null
  sourceUrl: string | null
  sourceProvider: string | null
  sourceExcerpt: string | null
  fitReason: string | null
  /** 0 (unusable) to 100 (ideal); null for venues added by hand. */
  fitScore: number | null
  bookingFriction: BookingFriction | null
  frictionNote: string | null
  footprintWarnings: string[]
  /** The cached logistics report, null until it has been worked out (and again after the coordinates change). */
  logistics: LogisticsReport | null
  logisticsFetchedAt: string | null
  status: LocationStatus
  notes: string | null
  /** Why the crew passed on it, while it is REJECTED; null when they did not say. */
  rejectionReason: string | null
  /** The recce photo shown as its picture (then `imageUrl` is that photo's short-lived link); null for the web page's picture. */
  coverPhotoId: string | null
  /** The tech recce checklist: answers by field name, each with who gave it and when. */
  recce: Record<string, RecceEntry>
  /** Who to talk to at the venue, as the user entered it. */
  contactName: string | null
  contactEmail: string | null
  contactPhone: string | null
  /** What the venue asks for the shoot, in the user's words. */
  quote: string | null
  /** The picture the venue's web page offers; null before it is looked up (imageCheckedAt null) and when it has none. */
  imageUrl: string | null
  imageCheckedAt: string | null
  createdAt: string
  updatedAt: string
}

/** Full replacement: a null field clears it. */
export interface UpdateContactRequest {
  name: string | null
  email: string | null
  phone: string | null
  quote: string | null
}

/** The user's own workflow fields (PUT, full replacement): a null note clears it. */
/** How a scene's venues are listed (LocationSort on the server). */
export type LocationSort = 'FIT' | 'NAME' | 'NEWEST' | 'STATUS'

export interface UpdateLocationRequest {
  status: LocationStatus
  notes: string | null
  /** Why the crew passed on it; only kept with REJECTED, and left as it was when absent. */
  rejectionReason?: string | null
}

/** A venue the user found themselves. Coordinates are given together or not at all. */
/** A candidate location as a row of a project-wide list: the essentials, and the scene it is for. */
export interface ProjectLocation {
  id: string
  sceneId: string
  sceneNumber: number | null
  sceneTitle: string
  name: string
  address: string | null
  latitude: number | null
  longitude: number | null
  sourceUrl: string | null
  fitScore: number | null
  fitReason: string | null
  bookingFriction: BookingFriction | null
  status: LocationStatus
  notes: string | null
  imageUrl: string | null
  createdAt: string
  updatedAt: string
}

/** How far a project's scouting has come. */
export interface ProjectProgress {
  scenes: number
  /** Scenes with at least one candidate location. */
  scenesWithLocations: number
  /** Scenes with a confirmed location. */
  scenesConfirmed: number
  locations: number
  locationsByStatus: Record<LocationStatus, number>
}

export interface CreateLocationRequest {
  name: string
  address: string | null
  latitude: number | null
  longitude: number | null
  sourceUrl: string | null
  notes: string | null
}

/** Decimal degrees; the server keeps six decimal places. */
export interface UpdateCoordinatesRequest {
  latitude: number
  longitude: number
}

export type OutreachTone = 'PROFESSIONAL' | 'FRIENDLY' | 'CONCISE'

/** What the user reports: the API never sends email itself. */
export type OutreachStatus = 'DRAFT' | 'SENT' | 'REPLIED'

/** An email to a venue's owner, written by the AI for the user to edit and send themselves. */
/** An outreach email as a row of a project-wide list: who was written to about which venue, and how far it got. */
export interface ProjectOutreach {
  id: string
  locationId: string
  locationName: string
  sceneId: string
  sceneNumber: number | null
  sceneTitle: string
  recipientName: string | null
  recipientEmail: string | null
  subject: string
  tone: OutreachTone
  status: OutreachStatus
  sentAt: string | null
  /** When the email was found unanswered for too long; null while it waits on no follow-up. */
  followUpFlaggedAt: string | null
  /** The earlier email this one chases; null for a first email. */
  followUpOfId: string | null
  createdAt: string
  updatedAt: string
}

/** What the project's outreach list can be narrowed to: a status, or the emails waiting on a follow-up. */
export type OutreachFilter = OutreachStatus | 'FOLLOW_UP'

/** A project's working settings. */
export interface ProjectSettings {
  /** Days a sent email may go unanswered before it is flagged for a follow-up (1 to 60, default 5). */
  followUpDays: number
  /** The chance of rain on a shoot day, in percent, from which the weather watch alerts the crew (1 to 100, default 60). */
  rainAlertPercent: number
  /** The day's highest wind speed, in km/h, from which the weather watch alerts the crew (5 to 200, default 40). */
  windAlertKmh: number
  /** What the aerial unit flies, for the report to name it; null when not given. */
  aerialAircraft: string | null
  /**
   * The aircraft's published in-flight wind limit in km/h, its limit for taking off and landing, and the height
   * above ground aerial shots are flown at. The three stand or fall together: all set describes an aerial unit,
   * all null says the production flies none.
   */
  aerialInFlightKmh: number | null
  aerialTakeoffKmh: number | null
  aerialHeightM: number | null
}

export type AlertKind = 'WEATHER' | 'FOLLOW_UP'

/** A cover set named by a weather alert. */
export interface AlertCover {
  locationId: string
  name: string
  trigger: string | null
}

/**
 * An alert for the signed-in person. `payload` holds its facts. WEATHER: scene, venue, day, reasons (RAIN, WIND),
 * rainChance, rainThreshold, windKmh, gustKmh, windThreshold, covers. FOLLOW_UP: venue, scene, subject, sentAt.
 */
export interface Alert {
  id: string
  kind: AlertKind
  projectId: string
  projectTitle: string
  sceneId: string | null
  locationId: string | null
  draftId: string | null
  payload: Record<string, unknown>
  read: boolean
  createdAt: string
}

export interface OutreachDraft {
  id: string
  locationId: string
  recipientName: string | null
  recipientEmail: string | null
  subject: string
  body: string
  tone: OutreachTone
  /** The model that wrote it. */
  generatedBy: string | null
  status: OutreachStatus
  /** Set by the server when the status leaves DRAFT, cleared when it goes back. */
  sentAt: string | null
  /** This email's own reply address, while reply tracking is set up; null otherwise. */
  replyTo: string | null
  /** When the email was found unanswered for too long; null while it waits on no follow-up. */
  followUpFlaggedAt: string | null
  /** The earlier email this one chases; null for a first email. */
  followUpOfId: string | null
  createdAt: string
  updatedAt: string
}

/** All optional; the tone defaults to PROFESSIONAL. */
export interface GenerateOutreachRequest {
  tone: OutreachTone
  recipientName: string | null
  recipientEmail: string | null
  /** Free text for the AI to work in, e.g. "we can shoot on a weekday". */
  additionalContext: string | null
}

/** Full replacement (PUT): null recipient fields clear them. */
export interface UpdateOutreachRequest {
  subject: string
  body: string
  tone: OutreachTone
  status: OutreachStatus
  recipientName: string | null
  recipientEmail: string | null
}

/** What one scouting run saved for a scene. */
/** Whether a venue's supply carries a lighting load. Arithmetic only; nothing is stored. */
export interface PowerPlan {
  verdict: 'FITS' | 'TIGHT' | 'NEEDS_MORE_POWER' | 'NO_SUPPLY_RECORDED'
  connectedWatts: number
  continuousWatts: number
  /** The supply current the 125% sizing rule asks for. */
  requiredAmps: number
  availableAmps: number
  circuitsNeeded: number
  /** Loads too big for one circuit, which need their own supply. */
  unplaceable: string[]
  shortfallWatts: number
  explanation: string[]
}

/** One lamp on the load list: `continuous` means it runs three hours or more. */
export interface PowerPlanLoad {
  name: string
  watts: number
  quantity: number
  continuous: boolean
}

export interface PowerPlanRequest {
  volts: number
  circuitAmps: number
  circuitCount: number
  loads: PowerPlanLoad[]
}

/** One answer on a venue's tech recce. */
export interface RecceEntry {
  value: string | number | boolean
  by: string | null
  byName: string | null
  at: string
}

/** Answers to change on a tech recce: a value per field name, null to clear one. */
export type RecceAnswers = Record<string, string | number | boolean | null>

/** A reply to an outreach email: one that came in by mail, or one a member pasted in. Never sent to the AI. */
export interface OutreachReply {
  id: string
  draftId: string
  source: 'INBOUND' | 'MANUAL'
  fromAddress: string | null
  fromName: string | null
  subject: string | null
  text: string | null
  receivedAt: string
  /** Who pasted it in. */
  recordedBy: string | null
}

export interface ManualReplyRequest {
  fromAddress?: string | null
  fromName?: string | null
  subject?: string | null
  text?: string | null
}

/** A recce photo; `url` and `thumbUrl` are short-lived links (refetch the list for fresh ones). */
export interface Photo {
  id: string
  locationId: string
  url: string
  thumbUrl: string
  width: number
  height: number
  /** Where it was taken, when the photo said. */
  latitude: number | null
  longitude: number | null
  uploadedBy: string | null
  /** Whether the venue's polaroid shows it. */
  cover: boolean
  createdAt: string
}

/** A photo just taken up; `suggestPin` when the venue has no position and the photo has one. */
export interface PhotoUpload {
  photo: Photo
  suggestPin: boolean
}

/** A venue in the user's own library: the facts that hold whatever the scene, with their tags and notes. */
export interface LibraryVenue {
  id: string
  /** The scouted venue it was saved from, while that still exists. */
  sourceLocationId: string | null
  name: string
  address: string | null
  latitude: number | null
  longitude: number | null
  sourceUrl: string | null
  imageUrl: string | null
  bookingFriction: BookingFriction | null
  frictionNote: string | null
  footprintWarnings: string[]
  contactName: string | null
  contactEmail: string | null
  contactPhone: string | null
  tags: string[]
  notes: string | null
  createdAt: string
  updatedAt: string
  /** How far from the point the list was sorted by, when it was and the venue has a position. */
  distanceKm?: number | null
}

export interface TagCount {
  tag: string
  venues: number
}

/** What a scouting run keeps to beyond the project's area; every field optional. */
export interface ScoutFilters {
  /** Where the radius is measured from, as an address; or a spot on the map in the two fields below. */
  baseAddress: string | null
  baseLatitude: number | null
  baseLongitude: number | null
  radiusKm: number | null
  /** The most a shooting day may cost, in the local currency; venues without a price are kept. */
  maxBudget: number | null
  /** Kinds of place to leave out, as free tags. */
  excludedTypes: string[]
  /** False leaves out private property; null means true. */
  includePrivate: boolean | null
}

/** How many venues a run's filters left out, by reason. */
export interface FilteredOut {
  outsideRadius: number
  overBudget: number
  excludedType: number
  privateProperty: number
}

export interface ScoutingResult {
  /** The new candidate locations, best fit first. */
  added: Location[]
  /** Venues found again that were already saved; left untouched. */
  alreadySaved: number
  /** Venues found but dropped because the AI could not assess them. */
  unassessed: number
  /** Search results left out because they were not about one venue (a directory, a "best of" list, an article). */
  notVenues: number
  /** Venues left out because the AI found them unusable for the scene, e.g. in another city. */
  unsuitable: number
  /** Venues the run's filters left out. */
  filteredOut?: FilteredOut
}

// The logistics report (com.cinescout.logistics.LogisticsReport). Local times are ISO-8601 with the
// location's own UTC offset, e.g. "2026-09-28T06:49:00-04:00".

export type SectionStatus = 'OK' | 'PARTIAL' | 'UNAVAILABLE'
export type FlyingVerdict = 'FLYABLE' | 'MARGINAL' | 'GROUNDED'
export type NoiseLevel = 'LOW' | 'MEDIUM' | 'HIGH'
export type SceneLight = 'DAWN' | 'DUSK' | 'GOLDEN_HOUR' | 'BLUE_HOUR' | 'NIGHT' | 'DAY'
export type WeatherBasis = 'FORECAST' | 'RECORDED' | 'PAST_YEAR'
export type PlaceKind =
  | 'HOSPITAL' | 'PHARMACY' | 'PARKING' | 'FOOD' | 'TOILETS' | 'FUEL' | 'LODGING' | 'HARDWARE' | 'GROCERY'
  | 'AIRPORT' | 'HELIPORT' | 'STADIUM' | 'RAILWAY' | 'EMERGENCY_STATION' | 'CONSTRUCTION' | 'MAJOR_ROAD'
  | 'SCHOOL' | 'NIGHTLIFE' | 'PLACE_OF_WORSHIP' | 'UNIT_BASE'

export interface TimeWindow {
  start: string
  end: string
}

export interface SolarDay {
  date: string
  /** Null when the sun does not rise (or set) that day. */
  sunrise: string | null
  sunset: string | null
  solarNoon: string
  daylightMinutes: number
  goldenHours: TimeWindow[]
  blueHours: TimeWindow[]
  /** The windows matching the scene's time of day; empty if unknown or it never occurs. */
  sceneWindows: TimeWindow[]
  /** Where the sun is at the start, middle and end of the scene's time that day; missing in older reports. */
  sunPath?: SunPosition[] | null
}

/** Whether the sun actually reaches the venue on one shoot day, once the buildings are taken into account. */
export interface ShadowDay {
  date: string
  sunOnTheSpot: TimeWindow[]
  inShade: TimeWindow[]
  sunMinutes: number
  shadeMinutes: number
  atMoments: SpotCheck[]
  blockers: ShadowBlocker[]
  /** The day in one line. */
  summary: string
}

/** What the spot has at one moment of the scene's own time. */
export interface SpotCheck {
  at: string
  sunUp: boolean
  inShade: boolean
  /** The building in the way, or null when the sun reaches the spot. */
  blockedBy: string | null
  text: string
}

/** A building that takes light off the spot. */
export interface ShadowBlocker {
  name: string
  heightMeters: number
  /** True when the height was worked out from the number of floors, not a measured tag. */
  heightEstimated: boolean
  distanceMeters: number
  minutes: number
}

/** The moon on one shoot day, for a scene shot in the dark. */
export interface MoonDay {
  date: string
  /** Null when the moon does not rise (or set) that day. */
  moonrise: string | null
  moonset: string | null
  /** How much of the disc is lit in the middle of the night this day leads into. */
  illuminationPercent: number
  /** "Waxing gibbous", "Full moon"... */
  phase: string
  /** When the moon is up and the sun is more than 6 degrees down. */
  moonlitDarkness: TimeWindow[]
  /** Where the moon is at the same moments as the sun's path. */
  moonPath: MoonPosition[]
  /** The phase, the light and the hours in one line. */
  summary: string
}

/** The moon at one moment, seen from the venue. */
export interface MoonPosition {
  at: string
  azimuth: number
  /** Degrees above the horizon; negative below it. */
  altitude: number
  compass: string
  /** "Moon from SW (225°), 18° high at 23:00". */
  text: string
}

/** The sun at one moment, seen from the venue. */
export interface SunPosition {
  /** Local time with offset. */
  at: string
  /** Degrees clockwise from true north. */
  azimuth: number
  /** Degrees above the horizon; negative below it. */
  elevation: number
  compass: string
  /** "Sun from SW (225°), 18° high at 16:00". */
  text: string
}

export interface WeatherDay {
  date: string
  basis: WeatherBasis
  /** The shoot date, or the same date in an earlier year when the basis is PAST_YEAR. */
  referenceDate: string
  summary: string | null
  temperatureMaxC: number | null
  temperatureMinC: number | null
  precipitationMm: number | null
  precipitationProbabilityPercent: number | null
  windSpeedMaxKmh: number | null
  windGustsMaxKmh: number | null
  cloudCoverPercent: number | null
  warnings: string[]
}

export interface NoiseSource {
  kind: PlaceKind
  name: string | null
  distanceMeters: number
  level: NoiseLevel
  advice: string
}

export interface NearbyService {
  kind: PlaceKind
  name: string | null
  distanceMeters: number
  latitude: number | null
  longitude: number | null
}

/** Somewhere the trucks could park near a venue. */
export interface UnitBaseSite {
  name: string | null
  /** "Open car park", "Roadside bays (lay-by)", "Rest area" or "Car park". */
  kind: string
  /** Spaces, where the map says. */
  capacity: number | null
  /** Roughly, from its outline; null for a point. */
  areaSquareMeters: number | null
  distanceMeters: number
  latitude: number | null
  longitude: number | null
}

export interface UnitBase {
  status: SectionStatus
  message: string | null
  radiusMeters: number
  /** The biggest first where the map says how big, then the nearest. */
  sites: UnitBaseSite[]
}

/** A stretch of a shoot day in the venue's local time, as "HH:MM:SS" wall-clock times. */
export interface LocalWindow {
  start: string
  end: string
}

/** One nearby source and when it is expected to be heard inside the shoot window. */
export interface NoiseSourceDay {
  /** The {@link PlaceKind} name, e.g. "CONSTRUCTION". */
  kind: PlaceKind
  name: string | null
  distanceMeters: number
  /** Empty when the source is expected to be silent, or its hours fall outside the shoot window. */
  windows: LocalWindow[]
  /** No daily rhythm is known for this kind, so it could be heard at any hour. */
  allDay: boolean
  /** The hours are a convention or a guess rather than something the data says. */
  assumed: boolean
  /** Why these hours, in one sentence. */
  basis: string
}

export type DayShape = 'WEEKDAY' | 'SATURDAY' | 'SUNDAY' | 'BANK_HOLIDAY'

/** One shoot day's answer to "will it be quiet when we are shooting?". */
export interface NoiseDay {
  date: string
  dayShape: DayShape
  shootWindow: LocalWindow
  /** The scene has no call and wrap time, so a default working day was used. */
  shootWindowAssumed: boolean
  sources: NoiseSourceDay[]
  /** Stretches with no expected source at all, longest first. */
  quiet: LocalWindow[]
  coveredMinutes: number
}

export interface QuietHours {
  status: SectionStatus
  message: string | null
  /** The shortest gap counted as a quiet window. */
  minQuietMinutes: number
  days: NoiseDay[]
}

/** One hour at the venue, in its own time zone. */
export interface AerialHour {
  /** Local time of day, "HH:mm:ss". */
  time: string
  /** The wind a weather app would show, at 10 m. */
  speed10mKmh: number | null
  /** The mean wind at the flight height, interpolated between the forecast's levels; null if none was reported. */
  speedAtHeightKmh: number | null
  /** The estimated gust at that height, derived from the 10 m gust factor; null when it could not be derived. */
  gustAtHeightKmh: number | null
  /** Null when the hour had no usable forecast. */
  verdict: FlyingVerdict | null
  reason: string
}

/** A stretch worth flying. `to` is the start of its last hour, so 09:00 to 11:00 covers three hours. */
export interface FlyingWindow {
  from: string
  to: string
  verdict: FlyingVerdict
}

export interface AerialDay {
  date: string
  /** The day's worst hour; null if no hour had a usable forecast. */
  verdict: FlyingVerdict | null
  summary: string
  hours: AerialHour[]
  windows: FlyingWindow[]
}

/** Whether the aerial unit can fly the shot: the wind at the height it is flown at, against the aircraft's limits. */
export interface Aerial {
  status: SectionStatus
  message: string | null
  aircraft: string | null
  inFlightLimitKmh: number
  takeoffLimitKmh: number
  heightMeters: number
  /** Whether that height is above the Open Category's 120 m ceiling. */
  aboveOpenCategoryCeiling: boolean
  days: AerialDay[]
  /** What the reader has to know for the figures not to mislead. */
  caveats: string[]
}

export interface LogisticsReport {
  version: number
  generatedAt: string
  position: { latitude: number; longitude: number; geocoded: boolean }
  /** The IANA zone of every local time in the report. */
  timeZone: string
  /** `assumed`: the scene has no dates, so the coming week was used; `truncated`: only the window's start is covered. */
  shootWindow: { start: string; end: string; assumed: boolean; truncated: boolean }
  solar: {
    timeOfDay: string | null
    sceneLight: SceneLight | null
    days: SolarDay[]
    /** The moon on each shoot day; empty for a daylight scene and missing in older reports. */
    moonDays?: MoonDay[] | null
  }
  /** Whether the buildings around the venue shade it; missing in reports made before it was added. */
  shadow?: {
    status: SectionStatus
    message: string | null
    radiusMeters: number
    buildingsUsed: number
    days: ShadowDay[]
  } | null
  weather: { status: SectionStatus; message: string | null; days: WeatherDay[] }
  environment: {
    status: SectionStatus
    message: string | null
    acousticSensitivity: AcousticSensitivity | null
    noiseRisk: NoiseLevel | null
    /** Loudest and nearest first. */
    noiseSources: NoiseSource[]
    /** The nearest few of each kind, grouped by kind. */
    nearbyServices: NearbyService[]
  }
  /** Missing in reports made before quiet hours were worked out. */
  quietHours?: QuietHours | null
  /** Missing in reports made before unit bases were looked up. */
  unitBase?: UnitBase | null
  /** Null when the production flies no aerial unit, and missing in reports made before it was added. */
  aerial?: Aerial | null
  notes: string[]
  /** Credits the data licences require to be shown with the data. */
  attribution: string[]
}

/** A video about a venue. Links are built from the id (see lib/video.ts), never taken from elsewhere. */
export interface Video {
  id: string
  title: string
  channel: string
  publishedAt: string | null
}

export interface LocationVideos {
  /** What was searched for: the venue's name and where it is. */
  query: string
  /** When the search ran; the server caches it for a week. */
  fetchedAt: string
  videos: Video[]
}

/** A call sheet as the crew sees it through a shared link. */
export type ActivityKind = 'VENUE' | 'SCOUTING' | 'OUTREACH' | 'CREW' | 'SCHEDULE' | 'COMMENT'

export type ActivityVerb =
  | 'VENUE_STATUS_CHANGED'
  | 'DIRECTOR_CALLED'
  | 'SCOUTED'
  | 'OUTREACH_STATUS_CHANGED'
  | 'MEMBER_JOINED'
  | 'MEMBER_LEFT'
  | 'MEMBER_REMOVED'
  | 'ROLE_CHANGED'
  | 'OWNERSHIP_TRANSFERRED'
  | 'SHOOT_DATES_CHANGED'
  | 'AVAILABILITY_CHANGED'
  | 'COVER_SET_CHANGED'
  | 'COMMENTED'

/** A line of a project's activity log; `payload` holds the facts the line needs, which differ by verb. */
export interface Activity {
  id: string
  kind: ActivityKind
  verb: ActivityVerb
  targetType: 'PROJECT' | 'SCENE' | 'LOCATION' | 'OUTREACH_DRAFT' | 'MEMBER' | 'COMMENT'
  targetId: string | null
  actorId: string | null
  /** As it was at the time; a guest's typed name when `payload.guest`. */
  actorName: string | null
  payload: Record<string, string | number | boolean | null>
  createdAt: string
}

/** A comment on a venue; `guest` when it came through a director link, under the name the guest typed. */
export interface VenueComment {
  id: string
  locationId: string
  parentId: string | null
  /** Null for a guest, or for a member whose account is gone (then `authorName` is null too). */
  authorId: string | null
  authorName: string | null
  guest: boolean
  body: string
  mentions: { userId: string; displayName: string }[]
  edited: boolean
  createdAt: string
  updatedAt: string
  /** On a thread's first comment: every reply, oldest first. */
  replies: VenueComment[]
}

export interface CommentRequest {
  body: string
  parentId?: string | null
  mentions: string[]
}

/** A guest's call on a venue through a director link. */
export type DirectorVerdict = 'APPROVE' | 'MAYBE' | 'NO'

/** What a director link is for: the whole project, or one scene. */
export interface DirectorScope {
  kind: 'project' | 'scene'
  id: string
}

export interface DirectorLink {
  token: string
  /** Null for a link to the whole project. */
  sceneId: string | null
  /** Whether it also shows private notes, quotes and the reasons behind fit scores. */
  showPrivate: boolean
  createdAt: string
}

/** A guest's call on a venue, under the name they typed: one per name per venue, the latest kept. */
export interface DirectorCall {
  id: string
  locationId: string
  guestName: string
  verdict: DirectorVerdict
  comment: string | null
  createdAt: string
  updatedAt: string
}

export interface DirectorCallRequest {
  guestName: string
  verdict: DirectorVerdict
  comment?: string | null
}

/** A venue as a director link shows it; `fitReason`, `notes` and `quote` are null unless the link shows them. */
export interface ShortlistVenue {
  id: string
  sceneId: string
  sceneTitle: string
  name: string
  address: string | null
  latitude: number | null
  longitude: number | null
  imageUrl: string | null
  fitScore: number | null
  bookingFriction: BookingFriction | null
  frictionNote: string | null
  warnings: string[]
  status: LocationStatus
  fitReason: string | null
  notes: string | null
  quote: string | null
  responses: DirectorCall[]
}

export interface PublicShortlist {
  projectTitle: string
  /** Set when the link is for one scene. */
  sceneTitle: string | null
  sharedBy: string | null
  showPrivate: boolean
  venues: Page<ShortlistVenue>
}

export interface PublicCallSheet {
  projectTitle: string
  locationArea: string | null
  preparedBy: string
  schedule: Schedule
  /** Only the moves already worked out; the rest PENDING. */
  moves: Moves
}

/** Company moves: on days with several venues, the drive from each to the next. */
export interface Moves {
  days: { date: string; moves: Move[]; carbon: MoveCarbon | null }[]
  /** Moves longer than this are flagged tooLong. */
  warnAfterMinutes: number
  attribution: string
  /** What the whole schedule's moves cost the air, or null if none could be worked out. */
  carbon: MoveCarbon | null
}

/**
 * The travel line of a carbon report: the one most tools leave at zero. Worked out from the road
 * distance and the UK government's published conversion factors.
 */
export interface MoveCarbon {
  kilograms: number
  kilometres: number
  /** What was assumed to be moving, e.g. "4 cars and 2 vans". Always shown: it is the only guess in the sum. */
  convoy: string
  /** kg CO2e the same journey would save with electric cars. */
  savingIfElectric: number
  text: string
}

export interface Move {
  fromLocationId: string
  fromName: string
  fromSceneId: string
  toLocationId: string
  toName: string
  toSceneId: string
  status: 'OK' | 'UNPLACED' | 'NO_ROUTE' | 'PENDING' | 'UNAVAILABLE'
  /** Without traffic, rounded up; null unless OK. */
  minutes: number | null
  kilometres: number | null
  tooLong: boolean
  /** "Starlite Diner to Neon Spoon Cafe: 21 min, 7.8 km by road". */
  text: string
  /** What this move costs the air, or null when there is no distance to work it from. */
  carbon: MoveCarbon | null
  /** Whether the unit's vehicles fit along the drive, or null when the move was not checked. */
  clearance: MoveClearance | null
}

/**
 * Whether the unit's vehicles fit along a move.
 *
 * The drive itself is worked out with a car profile, which knows nothing about a four-metre grip
 * truck, so this is the check the app owes its own routing.
 *
 * `found: 0` means nobody has surveyed the road, not that it is clear — which is why an unchecked
 * move is `null` and an empty one is `UNKNOWN`, never `CLEAR`.
 */
export interface MoveClearance {
  verdict: 'BLOCKED' | 'TIGHT' | 'UNKNOWN' | 'CLEAR'
  /** How many limits are recorded along the route. */
  found: number
  /** How many of them somebody has to go and look at. */
  toCheck: number
  /** Worst first. */
  limits: MoveLimit[]
  text: string
}

export interface MoveLimit {
  sort: 'HEIGHT' | 'WIDTH' | 'WEIGHT'
  verdict: 'BLOCKED' | 'TIGHT' | 'UNKNOWN' | 'CLEAR'
  road: string | null
  /** Metres for height and width, tonnes for weight; null when the tag carries no figure. */
  limit: number | null
  /** The tag's own text, so an unreadable one can be looked up and fixed in OpenStreetMap. */
  raw: string
  /** True when this is the structure's clearance rather than a posted sign. */
  physical: boolean
  latitude: number
  longitude: number
  text: string
}

/** Where a spot is, in words. */
export interface PlaceName {
  name: string
  latitude: number
  longitude: number
  attribution: string
}

/** What the command palette's search found, a few of each kind. */
export interface SearchResults {
  projects: { id: string; title: string; locationArea: string | null }[]
  scenes: { id: string; sceneNumber: number | null; title: string; projectId: string; projectTitle: string }[]
  venues: { id: string; name: string; address: string | null; status: LocationStatus; sceneId: string; sceneTitle: string; projectTitle: string }[]
}

export type BudgetCategory = 'VENUE' | 'PERMIT' | 'DEPOSIT' | 'CREW' | 'EQUIPMENT' | 'TRAVEL' | 'CATERING' | 'OTHER'
export type BudgetStatus = 'ESTIMATE' | 'COMMITTED' | 'PAID'

export interface BudgetItem {
  id: string
  category: BudgetCategory
  label: string
  amount: number
  status: BudgetStatus
  note: string | null
  locationId: string | null
  venueName: string | null
  sceneId: string | null
  addedByName: string | null
  createdAt: string
  updatedAt: string
}

export interface BudgetItemRequest {
  category: BudgetCategory
  label: string
  amount: number
  status: BudgetStatus
  note: string | null
  locationId: string | null
}

/** A production's budget, with its sums and the confirmed venues no line is for yet. */
export interface Budget {
  currency: string
  total: number | null
  totals: { planned: number; committed: number; paid: number; remaining: number | null }
  byCategory: { category: BudgetCategory; amount: number }[]
  items: BudgetItem[]
  unbudgetedVenues: { locationId: string; name: string; sceneId: string; sceneTitle: string; quote: string | null; shootDays: number | null }[]
}

export type ShotSize = 'WIDE' | 'FULL' | 'MEDIUM' | 'CLOSE_UP' | 'EXTREME_CLOSE_UP' | 'INSERT' | 'AERIAL' | 'OTHER'
export type ShotLightKind = 'BACKLIT' | 'SIDE_LIT' | 'FRONT_LIT' | 'SUN_DOWN'
export type ShotSunMissing = 'NO_VENUE' | 'NO_PIN' | 'NO_DATE' | 'NO_TIME' | 'NO_ZONE'

/** A shot, numbered in shooting order, with how the sun lights it at its planned time (or what is missing to tell). */
export interface Shot {
  id: string
  sceneId: string
  number: number
  description: string
  size: ShotSize | null
  cameraBearing: number | null
  plannedTime: string | null
  done: boolean
  locationId: string | null
  venueName: string | null
  venueConfirmed: boolean
  sun: { sun: { azimuth: number; elevation: number; compass: string; text: string }; light: ShotLightKind | null; golden: boolean; text: string } | null
  sunMissing: ShotSunMissing | null
}

export interface ShotRequest {
  description: string
  size: ShotSize | null
  cameraBearing: number | null
  plannedTime: string | null
  done: boolean
  locationId: string | null
}

/** What weather plan B did: the backup venue pencilled for the day, and the email drafted to its owner, or why not. */
export interface PlanBResult {
  availability: Availability[]
  draft: OutreachDraft | null
  draftProblem: string | null
}

/** How the AI read a reference photo: the kind of place, its look, and what to search for. */
export interface PhotoLook {
  settingType: string
  visualMood: string | null
  features: string[]
  searchPhrase: string
}

export interface PhotoScoutingResult {
  look: PhotoLook
  result: ScoutingResult
}

/** The overview across the person's active productions. */
export interface Dashboard {
  totals: { productions: number; scenes: number; lockedScenes: number; venuesInPlay: number; followUps: number }
  upcoming: {
    sceneId: string
    sceneNumber: number | null
    sceneTitle: string
    projectId: string
    projectTitle: string
    date: string
    callTime: string | null
    venueId: string | null
    venueName: string | null
    venueImageUrl: string | null
  }[]
  freshFinds: {
    locationId: string
    name: string
    address: string | null
    fitScore: number | null
    imageUrl: string | null
    status: LocationStatus
    sceneId: string
    sceneTitle: string
    projectTitle: string
  }[]
  activity: { line: Activity; projectId: string; projectTitle: string }[]
}
