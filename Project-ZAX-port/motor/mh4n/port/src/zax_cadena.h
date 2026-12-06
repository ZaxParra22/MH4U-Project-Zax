// (0.2.0-beta 122, Project Zax) The great sword's new chain, the app's «Menú › Controles › Ataques».
//
// Zax: «quiero recrear este ataque y adaptarlo a nuestros botones… al activar estará presente la nueva forma de atacar y
// apagar la que tiene el juego… considerando mis botones vivos». The chain is Tajo cargado → held again Tajo cargado
// fuerte → held again Tajo cargado absoluto, on the «Botones vivos» Ataque key. The app drives the game's own moves with
// the buttons (the game's kick, given by the key itself, then the hold of the strong charge): no move of the game's is
// changed and nothing new is drawn by the game. What is here is only what the buttons cannot do:
//   - more damage: a hit of the strong slash takes a tenth of itself again from the monster's health; the absolute's
//     slam (the game's strong slash, into the ground) brings its big blow with it, 45 % of that hit as a number of its
//     own two frames later (Zax's clip, studied whole: the swing's last blow, into the ground, is the one that counts) (the health a monster keeps, + 0x3e8, as hunt_aids.cpp reads it). Only in
//     a quest this console hunts alone (a room keeps every console's health the same: a write here would not be the
//     room's), never below 1 (the game's own hit is the one that fells it), and only for a drop the game placed at a hit
//     (the monster's + 0x1338 moved: not poison, not a bomb's place);
//   - the impact: the absolute's big blow pauses the game a moment (the game's frame is held: everything stops, as a
//     hit-stop does) and the app flashes the picture;
//   - the absolute's charge takes longer (Zax: «al cargar después de la segunda hace más carga»): the game's own charge
//     clock (work + 0x170, the ticks its levels come from) runs at kAbsoluteChargePace while it is charged;
//   - the hunter's halo: while the chain is on and the sword is being charged, its colour by the level (white, yellow,
//     orange; red for the absolute), drawn by the app over the hunter (hunt_aids.cpp places it, zax_main.cpp draws it).
// The moves (USA 1.3.0, read in the game's own code; nothing measured on a phone yet). The great sword's actions are
// the hunter's act_st 4 (state + 0x371) and its act_no (state + 0x372), dispatched by the weapon's virtual + 0xd4
// (0x00c9accc, a table of 51 cases):
//   0x13, 0x16, 0x18  the charge (0x00c9bb78: the charge's step 0x00c9a600 with its first table); let go, it asks the
//                     game (0x00b23c48, "the next action") for the charged slash 0x1a, 0x1b or 0x1c (0x00c9c0e0, the
//                     game's motions 0x580 to 0x582)
//   0x1e, 0x30        the strong charge (0x00c9c798: the same charge's step with its second table, the game's motion
//                     0x585; 0x30 comes in through 0x570 first): let go, the strong charged slash 0x1f
//   0x1f              the strong charged slash (0x00c9cafc: the game's motion 0x587, its own attack data 0x01033d04
//                     and, at level 3, its own camera shake and effects)
// (123, Zax: «¿por qué metes el botón de patear dentro de los controles de ataque? que siga como botón independiente»)
// While the finger holds Ataque over a charged slash or a strong one, the game is not given that press (the pad's
// commands pressed this frame, PadStep): it never starts its kick from Ataque (the kick stays the port's own Patada
// key). When the game leaves the slash (its hit landed, its end), the chain asks it for the strong charge (0x1e); the
// finger is still on Ataque, so the game's own hold keeps charging. The step is the engine's: after a charged slash the
// strong (2), after the chain's strong slash the absolute (3), after the absolute nothing (the chain starts again).
// (124 made the absolute the game's 0x2f, a spin and a vault. 125, Zax, with a clip of World's great sword: «el ataque
// no es dar vuelta después de atacar») The absolute is the game's strong charged slash again (its own rise over the head
// and its slam), with its second blow: one big swing, two hits, the second the strong one, as the clip's «Tajo
// cargado real». (125, Zax: «que se haga al deslizar la espada con el botón de bloqueo») The step to the next slash is
// the finger's slide from Ataque onto Bloqueo in a slash's window (the clip's «Embestida»): the app gives the game
// Ataque's press only then (a press of Ataque alone in the window is nobody's) and no guard; the game's own follow-up of
// that press is turned into the strong charge the frame it starts, or, if the slash had ended, its answer from where
// the hunter stands within kAfterFrames. Nothing is written while the chain is off. (The app's functions, GsChainState
// and the rest, are in hooks.cpp after Weapon(): this file is included inside the file's own unnamed namespace.)
// (127, Zax: «quita eso [deslizar]… el cazador no da su ataque definitivo»; «el muñeco debe dar una vuelta apoyándose
// sobre su arma, la arma en el piso y el muñeco se impulsa… y luego manda golpe… 2 golpes seguidos, el primero suave,
// el siguiente pesado… la espada que no salga del suelo») The step is holding Ataque again (as in 125). It no longer
// waits for the slash's end: once the slash's blow has landed (its motion past kTurn*Frame), the strong charge is asked
// for before the hunter's update, with no kick in between (the game's own follow-up is still turned if it comes
// first). The absolute, let go: the strong slash falls at once (its motion from kFallFrom, the sword over the head)
// into the ground: the first hit, the game's own. With the sword in the ground (kPlantedFrame) the hunter vaults on
// it: his whole body makes one turn forward about his sword hand, pushing up (kVaultLift) with his legs tucked, while
// that hand keeps its place and its turn, so the sword stays where it is, in the ground. Through the poses the model
// keeps of its joints while a motion blends in (zax_drink_legs_game.inc: the list at the model's + 0xc00; the
// hunter's second motion, weightless, blending for as long as the vault lasts; his first motion held at its frame):
// the game itself takes them before it makes the joints' matrices. As he lands, the strong slash again, from the
// sword over the head down into the ground: the second hit, the heavy one (the charge's level as let go, its shake,
// and the chain's second blow, pause and flash); then it plays out whole. If anything is not as it should be, the
// vault is let go and the game's own slash goes on.
#pragma once

namespace ZaxCadena {

constexpr int kBonusStrong = 10;           // percent of the strong slash's hit added
constexpr int kSecondBlow = 45;            // the absolute's second blow, percent of its first hit
constexpr float kAbsoluteChargePace = 0.85f;
constexpr u32 WORK_CHARGE_TIME = 0x170;    // f32: the game's ticks held (zax_vivos.h)
constexpr std::int64_t kWindowNs = 1'600'000'000;      // a slash let go: its hits land within this
constexpr int kImpactMs = 110;                         // the absolute's pause (128: heavier, the finishing blow)
constexpr std::int64_t kFlashNs = 2'000'000'000;

std::atomic<bool> on{false};
std::atomic<int> held{0};        // the slash the finger holds now: 0 none, 1 charge, 2 strong, 3 absolute
std::atomic<int> struck{0};      // the last slash let go...
std::atomic<std::int64_t> struck_ns{0};  // ...and when
std::atomic<bool> impact_used{false};
std::atomic<bool> pause_now{false};
std::atomic<std::int64_t> flash_ns{0};
std::atomic<int> glow{0};
std::atomic<int> want{0};                 // the step the finger asks for now (2 strong, 3 absolute), 0 none...
std::atomic<std::int64_t> want_ns{0};     // ...since when (it is dropped after kWantNs)
constexpr std::int64_t kWantNs = 2'500'000'000;
constexpr u8 ACT_WEAPON = 4;
constexpr u16 ACT_STRONG_CHARGE = 0x1e, ACT_STRONG_CHARGE_IN = 0x30, ACT_STRONG_SLASH = 0x1f;
GameAddr FN_NEXT_ACTION{0x00b23c48};      // (hunter, act_st, act_no, flags): the game's own "next action"
// (125) the follow-up the finger's slide asks for may come after the slash has ended: within this many frames
constexpr u64 kAfterFrames = 60;
// (126b) the strong charge as soon as the slash's blow has landed: the frame of each slash's motion from which it is
// asked for (the charged slash 0x580: its sword in the ground from frame 42; the strong slash 0x587: from frame 51)
constexpr u16 MOTION_CHARGED_SLASH = 0x580, MOTION_STRONG_SLASH = 0x587;
constexpr float kTurnChargedFrame = 50.0f;
// (127) the absolute: the fall, the vault on the sword in the ground, the heavy fall
constexpr u32 WORK_CHARGE_LEVEL = 0x174;  // u8: the charge's level (the strong slash's power and shake)
constexpr float kFallFrom = 36.0f;        // 0x587: its sword over the head
constexpr float kPlantedFrame = 48.0f;    // 0x587: its sword in the ground IN FRONT of him (by 60 it is at his side)
constexpr int kVaultFrames = 32;          // (128, Zax: «muy cargado y no acelerado») the vault's game frames: about a second
constexpr float kVaultLift = 60.0f;       // his push up at the vault's middle (the sword's tip stays in the ground)
constexpr float kVaultKnee = 1.75f;       // his legs tucked at the vault's middle (radians at the knee)
constexpr float kVaultRelease = 6.0f;     // frames his joints take back to the game's motion
// (128) the handspring on the hilt, by phase of the vault's t (0 to 1): he loads his weight (the hips down, the knees
// bent), pushes (the arms straight, the shoulders up), goes over the hilt (tucked, the head down, the shoulders on a
// circle about the sword hand from behind to in front), lets go, flies on by his own momentum and lands, the knees
// taking his weight. Worked out in Python first (the device's ~/re/vault3.py), line for line as here.
constexpr float kLoadEnd = 0.22f, kPushEnd = 0.40f, kLetGo = 0.68f, kLand = 0.86f;
constexpr float kSink = 14.0f;            // the hips down as he loads
constexpr float kOver = 1.35f;            // his shoulders end in front of the hilt this much (of how far behind they began)
constexpr float kCarry = 70.0f;           // on from there after he lets go (his momentum)
constexpr float kHop = 34.0f;             // his rise as he leaves the hilt
constexpr float kTuck = 1.9f, kSpineArch = -0.30f, kSpineTuck = 0.55f, kHeadTuck = 0.55f, kShrug = 0.45f, kKneeLand = 0.9f;
constexpr u32 kStatePlace = 0x10;         // f32 x, y, z: the hunter's place (his state's)
constexpr u32 kHunterFacing = 0xa350;     // u16: where he faces (sin, cos of it: x, z)
constexpr float kGrip = 14.0f;            // the other hand on the grip, below the sword hand
constexpr u8 HIPS = 0, SPINE = 2, CHEST = 3, HEAD = 4, CLAVICLE_R = 5, UPPER_ARM_R = 6, CLAVICLE_L = 9, UPPER_ARM_L = 10,
             FOREARM_L = 11, HAND_L = 12, FOREARM = 7, SWORD_HAND = 8, THIGH_L = 14, SHIN_L = 15, THIGH_R = 17, SHIN_R = 18;  // (the motions' numbers)
enum class Abs { Idle, First, Vault, Heavy };
Abs abs_now = Abs::Idle;
u64 abs_at = 0;                           // the frame the absolute's last step began
int abs_level = -1;                       // the charge's level as the absolute was let go
bool abs_fell = false;                    // its first fall's frame was set
bool turned_early = false;                // this slash's strong charge was asked for already
int after_step = 0;                       // the step a slash that ended asks for (2 or 3), 0 none...
u64 after_frame = 0;                      // ...and when it ended
u16 last_act = 0xffff;
float charge_seen = -1;
int slash_step = 0;                       // the chain's step of the last strong slash (0: the game's own)
bool in_slash = false;                    // the hunter is in a slash now (PadStep)
int chain_step = 0;                       // the step of the strong charge or slash now running (2 or 3), 0 none
bool Slash(u16 act) { return act == 0x1a || act == 0x1b || act == 0x1c || act == ACT_STRONG_SLASH; }
// the hunter's middle for the halo (his model's bounding sphere's centre, + 0x168, as hunt_aids.cpp reads a monster's:
// the same model class's field), kept while the halo is lit
constexpr u32 HUNTER_CENTER = 0x168;
std::mutex center_mutex;
float center[3]{};
bool center_known = false;

std::int64_t Now() {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch())
        .count();
}

/// Once a game frame, after ZaxVivos::Frame: the halo's level from the game's own charge, and the impact's pause.
/// The chain's moves: the strong charge asked of the game when the finger wants it, and which step each strong slash
/// is (its added damage and, the absolute's, its impact).
void Drive(RCtx* ctx) {
    int weapon = -1;
    const u32 hunter = on.load(std::memory_order_relaxed) ? LocalHunter(ctx, &weapon) : 0;
    if (hunter == 0 || weapon != 0 || !P().GuestMapped(hunter + ZaxVivos::HUNTER_STATE, 4)) {
        last_act = 0xffff, chain_step = 0, charge_seen = -1, in_slash = false, slash_step = 0, after_step = 0;
        abs_now = Abs::Idle, turned_early = false;
        return;
    }
    const u32 state = rd32(ctx, hunter + ZaxVivos::HUNTER_STATE);
    if (!HeapPointer(state) || !P().GuestMapped(state + ZaxVivos::STATE_ACT_NO, 2)) return;
    const u8 act_st = rd8(ctx, state + ZaxVivos::STATE_ACT_ST);
    const u16 act_no = rd16(ctx, state + ZaxVivos::STATE_ACT_NO);
    u16 act = act_st == ACT_WEAPON ? act_no : 0xffff;
    // (130: the hunter's every action is no longer written in the log while the chain is on: it was there to learn
    // the moves, and it wrote a line for each of them)
    int w = want.load(std::memory_order_relaxed);
    if (w > 0 && Now() - want_ns.load(std::memory_order_relaxed) > kWantNs) want.store(w = 0, std::memory_order_relaxed);
    // (124b, Zax: «la patada bloquea la secuela… que solo sea golpes, y sin cortes») The finger's press reaches the game
    // again: its own follow-up of the slash (the kick, 0x1d; after a strong slash its own 0x2f) is what lets the chain go
    // on, and it is turned into the strong charge the frame it starts. A slash that ends with no follow-up (the hunter
    // out of his weapon's actions: 123 waited for one of them and the chain stopped there) gets its strong charge too.
    if (w > 0) {
        const bool left_slash = Slash(last_act) && act != last_act && !Slash(act) && act != ACT_STRONG_CHARGE &&
                                act != ACT_STRONG_CHARGE_IN && abs_now == Abs::Idle && !turned_early;
        // the step is the engine's own: after the chain's strong slash, the absolute; after the absolute, none
        // (128, Zax: «hazlo 2 nomás y que el último sea para esas vueltas») after the charged slash, the absolute's
        int step = last_act == ACT_STRONG_SLASH ? 0 : 3;
        // (125) the slide came as the slash had already ended: the game's answer to the press (a move of its own from
        // where the hunter stands) is the follow-up, within kAfterFrames of the slash's end
        const bool after = !left_slash && after_step > 0 && frames - after_frame <= kAfterFrames && act_st == ACT_WEAPON &&
                           act != last_act && !Slash(act) && act != ACT_STRONG_CHARGE && act != ACT_STRONG_CHARGE_IN;
        if (after) step = after_step;
        if ((left_slash || after) && step > 0) {
            CallGame(ctx, FN_NEXT_ACTION, {hunter, ACT_WEAPON, ACT_STRONG_CHARGE, 0});
            LogInfo("cadena: the strong charge for step {}: the game went from the slash {:02X} to {}:{:02X}", step,
                    last_act, act_st, act_no);
            chain_step = step, after_step = 0;
            want.store(0, std::memory_order_relaxed);
            act = rd8(ctx, state + ZaxVivos::STATE_ACT_ST) == ACT_WEAPON ? rd16(ctx, state + ZaxVivos::STATE_ACT_NO) : 0xffff;
        }
    }
    // (125) a slash of the chain that ended: the step its follow-up would be, for a slide that comes late
    if (Slash(last_act) && act != last_act && !Slash(act)) {
        after_step = last_act == ACT_STRONG_SLASH ? 0 : 3;
        after_frame = frames;
    } else if (after_step > 0 && frames - after_frame > kAfterFrames) {
        after_step = 0;
    }
    in_slash = Slash(act);
    if (act == ACT_STRONG_SLASH && last_act != ACT_STRONG_SLASH) slash_step = chain_step;
    if (act == ACT_STRONG_SLASH && last_act != ACT_STRONG_SLASH && chain_step == 2) {
        impact_used.store(false, std::memory_order_relaxed);
        struck_ns.store(Now(), std::memory_order_relaxed);
        struck.store(chain_step, std::memory_order_relaxed);
        LogInfo("cadena: the strong charged slash");
    }
    // (127) the absolute let go: its first fall, its vault and its heavy fall are PadStep's
    if (act == ACT_STRONG_SLASH && last_act != ACT_STRONG_SLASH && chain_step == 3) {
        abs_level = -1;
        if (P().GuestMapped(hunter + ZaxVivos::HUNTER_WORK, 4)) {
            const u32 work = rd32(ctx, hunter + ZaxVivos::HUNTER_WORK);
            if (HeapPointer(work) && P().GuestMapped(work + WORK_CHARGE_LEVEL, 1)) abs_level = rd8(ctx, work + WORK_CHARGE_LEVEL);
        }
        abs_now = Abs::First, abs_at = frames, abs_fell = false;
        LogInfo("cadena: the absolute: let go (charge level {})", abs_level);
    }
    if (abs_now != Abs::Idle && frames - abs_at > 400) abs_now = Abs::Idle;  // (never stuck)
    if (!Slash(act)) turned_early = false;
    // the absolute's charge, slower: what the game added to its clock since the last frame, at kAbsoluteChargePace
    if (chain_step == 3 && (act == ACT_STRONG_CHARGE || act == ACT_STRONG_CHARGE_IN) &&
        P().GuestMapped(hunter + ZaxVivos::HUNTER_WORK, 4)) {
        const u32 work = rd32(ctx, hunter + ZaxVivos::HUNTER_WORK);
        if (HeapPointer(work) && P().GuestMapped(work + WORK_CHARGE_TIME, 4)) {
            const float t = ReadF32(ctx, work + WORK_CHARGE_TIME);
            if (std::isfinite(t) && charge_seen >= 0 && t > charge_seen && t - charge_seen < 8.0f) {
                const float slower = charge_seen + (t - charge_seen) * kAbsoluteChargePace;
                WriteF32(ctx, work + WORK_CHARGE_TIME, slower);
                charge_seen = slower;
            } else {
                charge_seen = std::isfinite(t) && t >= 0 ? t : -1;
            }
        }
    } else {
        charge_seen = -1;
    }
    if (act != ACT_STRONG_CHARGE && act != ACT_STRONG_CHARGE_IN && act != ACT_STRONG_SLASH) chain_step = 0;
    last_act = act;
}

// -- (127) the vault: the poses his joints are kept at --
void QuatMul(const float* a, const float* b, float* q) {  // q = a * b (x, y, z, w)
    q[0] = a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1];
    q[1] = a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0];
    q[2] = a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3];
    q[3] = a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2];
}
void QuatTurn(const float* q, const float* v, float* out) {  // out = q v q*
    const float c[4] = {-q[0], -q[1], -q[2], q[3]}, p[4] = {v[0], v[1], v[2], 0.0f};
    float t[4], r[4];
    QuatMul(q, p, t);
    QuatMul(t, c, r);
    out[0] = r[0], out[1] = r[1], out[2] = r[2];
}
void QuatAxis(float x, float y, float z, float angle, float* q) {
    const float h = 0.5f * angle, sn = std::sin(h);
    q[0] = x * sn, q[1] = y * sn, q[2] = z * sn, q[3] = std::cos(h);
}
void QuatSlerp(const float* a, const float* b0, float t, float* q) {
    float b[4] = {b0[0], b0[1], b0[2], b0[3]};
    float d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3];
    if (d < 0.0f) {
        for (float& c : b) c = -c;
        d = -d;
    }
    float wa = 1.0f - t, wb = t;
    if (d < 0.9995f) {
        const float th = std::acos(std::min(d, 1.0f)), sn = std::sin(th);
        wa = std::sin((1.0f - t) * th) / sn, wb = std::sin(t * th) / sn;
    }
    float n = 0.0f;
    for (int k = 0; k < 4; ++k) q[k] = wa * a[k] + wb * b[k], n += q[k] * q[k];
    n = std::sqrt(n);
    for (int k = 0; k < 4; ++k) q[k] /= n;
}
struct Vault {
    int state = 0;                        // 0 none, 1 vaulting, 2 letting go
    u32 hunter = 0, count = 0, list = 0, kept = 0;
    int frames = 0, step = 0;
    float held = 0;                       // the first motion's frame, held while he vaults
    int hips = -1, hand = -1, legs[4] = {-1, -1, -1, -1};
    float q[256][4], p[256][3];           // every joint's pose against its parent as the vault began
    float pivot[3]{}, forearm[4]{};       // his sword hand's place and his forearm's turn, in the model's own space
    float hand_turn[4]{}, upright[4]{};   // his sword hand's turn in the model's own space, and the one with the blade
                                          // straight down (the sword upright in the ground, as in Zax's clips)
    // (128) the handspring: every joint's parent, the joints by the motions' numbers, and the measures it starts from
    bool spring = false;                  // false: the arms' chains are not as the motions know them (127's turn instead)
    int parent[256];
    int num[20];
    float sh0[3]{};                       // his sword arm's shoulder as it began (the model's space)
    float r0 = 0, a0 = 0, side = 0;       // that shoulder about the sword hand: how far, at what angle from straight up
    float l_up = 0, l_fo = 0, l_up2 = 0, l_fo2 = 0;  // his arms' bones
    float travel = 0;                     // how far his place has gone forward (the world's), as the model's +z
} vault;

// -- (128) the handspring's sums (quaternions x, y, z, w; the bones along their own x) --
float Smooth(float x) {
    x = std::clamp(x, 0.0f, 1.0f);
    return x * x * (3.0f - 2.0f * x);
}
float Phase(float t, float a, float b) { return Smooth((t - a) / (b - a)); }
void QuatConj(const float* q, float* c) { c[0] = -q[0], c[1] = -q[1], c[2] = -q[2], c[3] = q[3]; }
void QuatNorm(float* q) {
    const float n = std::sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
    if (n > 1e-8f)
        for (int k = 0; k < 4; ++k) q[k] /= n;
}
float Length(const float* v) { return std::sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]); }
void Cross(const float* a, const float* b, float* c) {
    c[0] = a[1] * b[2] - a[2] * b[1], c[1] = a[2] * b[0] - a[0] * b[2], c[2] = a[0] * b[1] - a[1] * b[0];
}
float Dot(const float* a, const float* b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
/// The turn whose x and y axes are these (y made square to x).
void FrameQuat(const float* x0, const float* y0, float* q) {
    float x[3] = {x0[0], x0[1], x0[2]}, y[3] = {y0[0], y0[1], y0[2]}, z[3];
    float n = Length(x);
    for (float& c : x) c /= n;
    const float d = Dot(y, x);
    for (int k = 0; k < 3; ++k) y[k] -= d * x[k];
    n = Length(y);
    for (float& c : y) c /= n;
    Cross(x, y, z);
    // m's columns are x, y, z: m[r][c]
    const float m00 = x[0], m10 = x[1], m20 = x[2], m01 = y[0], m11 = y[1], m21 = y[2], m02 = z[0], m12 = z[1], m22 = z[2];
    const float tr = m00 + m11 + m22;
    if (tr > 0.0f) {
        const float s = std::sqrt(tr + 1.0f) * 2.0f;
        q[0] = (m21 - m12) / s, q[1] = (m02 - m20) / s, q[2] = (m10 - m01) / s, q[3] = 0.25f * s;
    } else if (m00 >= m11 && m00 >= m22) {
        const float s = std::sqrt(1.0f + m00 - m11 - m22) * 2.0f;
        q[0] = 0.25f * s, q[1] = (m01 + m10) / s, q[2] = (m02 + m20) / s, q[3] = (m21 - m12) / s;
    } else if (m11 >= m22) {
        const float s = std::sqrt(1.0f + m11 - m00 - m22) * 2.0f;
        q[0] = (m01 + m10) / s, q[1] = 0.25f * s, q[2] = (m12 + m21) / s, q[3] = (m02 - m20) / s;
    } else {
        const float s = std::sqrt(1.0f + m22 - m00 - m11) * 2.0f;
        q[0] = (m02 + m20) / s, q[1] = (m12 + m21) / s, q[2] = 0.25f * s, q[3] = (m10 - m01) / s;
    }
    QuatNorm(q);
}
/// Every joint's pose in the model's own space from their poses against their parents (parents first).
void Forward(u32 count, float (*lq)[4], float (*lp)[3], float (*mq)[4], float (*mp)[3]) {
    for (u32 i = 0; i < count; ++i) {
        const int u = vault.parent[i];
        if (u < 0) {
            std::memcpy(mq[i], lq[i], sizeof mq[i]);
            std::memcpy(mp[i], lp[i], sizeof mp[i]);
            continue;
        }
        float r[3];
        QuatMul(mq[u], lq[i], mq[i]);
        QuatNorm(mq[i]);
        QuatTurn(mq[u], lp[i], r);
        for (int k = 0; k < 3; ++k) mp[i][k] = mp[u][k] + r[k];
    }
}
/// Two bones: shoulder joint sh's upper arm (to el), el's forearm (to ha); the hand at target, bent the way the elbow
/// already is. hand_turn (the model's space) or nullptr to leave the hand's own.
void Reach(int sh, int el, int ha, const float* target, float l1, float l2, const float* hand_turn, float (*lq)[4],
           float (*mq)[4], float (*mp)[3]) {
    const float* S = mp[sh];
    float d[3] = {target[0] - S[0], target[1] - S[1], target[2] - S[2]};
    const float dist = Length(d);
    const float dc = std::clamp(dist, std::fabs(l1 - l2) + 1e-3f, l1 + l2 - 1e-3f);
    float dn[3];
    for (int k = 0; k < 3; ++k) dn[k] = d[k] / (dist > 1e-6f ? dist : 1.0f);
    float pole[3] = {mp[el][0] - S[0], mp[el][1] - S[1], mp[el][2] - S[2]};
    const float pd = Dot(pole, dn);
    for (int k = 0; k < 3; ++k) pole[k] -= pd * dn[k];
    if (Length(pole) < 1e-3f) {
        const float ax[3] = {1, 0, 0}, ay[3] = {0, 1, 0};
        Cross(dn, std::fabs(dn[0]) < 0.9f ? ax : ay, pole);
    }
    const float pl = Length(pole);
    for (float& c : pole) c /= pl;
    const float a = std::acos(std::clamp((l1 * l1 + dc * dc - l2 * l2) / (2.0f * l1 * dc), -1.0f, 1.0f));
    float E[3], H[3], up[3], fo[3], yref[3], q_up[4], q_fo[4], c[4];
    for (int k = 0; k < 3; ++k) {
        E[k] = S[k] + dn[k] * l1 * std::cos(a) + pole[k] * l1 * std::sin(a);
        H[k] = S[k] + dn[k] * dc;
        up[k] = E[k] - S[k], fo[k] = H[k] - E[k];
    }
    const float y[3] = {0, 1, 0};
    QuatTurn(mq[sh], y, yref);
    FrameQuat(up, yref, q_up);
    QuatTurn(mq[el], y, yref);
    FrameQuat(fo, yref, q_fo);
    QuatConj(mq[vault.parent[sh]], c);
    QuatMul(c, q_up, lq[sh]);
    QuatNorm(lq[sh]);
    QuatConj(q_up, c);
    QuatMul(c, q_fo, lq[el]);
    QuatNorm(lq[el]);
    if (hand_turn != nullptr) {
        QuatConj(q_fo, c);
        QuatMul(c, hand_turn, lq[ha]);
        QuatNorm(lq[ha]);
    }
}
/// A joint's pose against its parent turned about its own axis.
void TurnLocal(float* q, float x, float y, float z, float angle) {
    float t[4], r[4];
    QuatAxis(x, y, z, angle, t);
    QuatMul(q, t, r);
    std::memcpy(q, r, sizeof r);
    QuatNorm(q);
}

/// Why the vault cannot be made now (nullptr: it can): the hunter's second motion and his joints.
const char* VaultMissing(RCtx* ctx, u32 hunter, u32* count, u32* list, u32* kept) {
    if (!drink_legs_usable) return "this code library has not the model's functions for it";
    if (drink_legs.Busy()) return "the drink's legs have his second motion";
    if (rd32(ctx, hunter + MODEL_MOTIONS_USED) < 2) return "his model plays one motion only";
    *count = rd32(ctx, hunter + MODEL_JOINTS), *list = rd32(ctx, hunter + MODEL_JOINT_LIST);
    *kept = rd32(ctx, hunter + MODEL_KEPT);
    if (*count < 20 || *count > 255 || !HeapPointer(*list) || !HeapPointer(*kept)) return "his joints are not there";
    const u32 second = hunter + MODEL_MOTIONS + MOTION_SIZE;
    if (rd16(ctx, second + MOTION_NUMBER) != 0xffff) return "the game plays a second motion of his itself";
    if (!HeapPointer(rd32(ctx, second + MOTION_RECORDS))) return "his second motion has no records";
    const u32 functions = rd32(ctx, hunter);
    if (functions < 0x00100000 || functions >= 0x08000000 || (functions & 3) != 0 ||
        rd32(ctx, functions + MODEL_SET_MOTION_SLOT) != FN_MODEL_SET_MOTION)
        return "his class sets its motions in a way of its own";
    return nullptr;
}

void VaultStop(RCtx* ctx) {
    if (vault.state == 0) return;
    const u32 second = vault.hunter + MODEL_MOTIONS + MOTION_SIZE;
    if (rd16(ctx, second + MOTION_NUMBER) == MOTION_STRONG_SLASH &&
        (rd32(ctx, second + MOTION_ATTRIBUTES) & MOTION_NO_PLACE) != 0) {  // (still ours: the game did not take it)
        for (u32 i = 0; i < vault.count; ++i)
            if (rd32(ctx, vault.kept + i * KEPT_SIZE) == 1) wr32(ctx, vault.kept + i * KEPT_SIZE, 0xffffffff);
        wr16(ctx, second + MOTION_STATE, rd16(ctx, second + MOTION_STATE) & ~MOTION_BLENDING);
        WriteF32(ctx, second + MOTION_BLEND_TOTAL, 0.0f);
        WriteF32(ctx, second + MOTION_BLEND_LEFT, 0.0f);
        WriteF32(ctx, second + MOTION_HELD, 0.0f);
        CallGameFloats(ctx, FN_MODEL_SET_MOTION, {vault.hunter, 1, 0xffff, 0}, {0.0f, 0.0f, 1.0f});
    } else {
        LogInfo("cadena: the vault: the game took his second motion ({:#06x})", rd16(ctx, second + MOTION_NUMBER));
    }
    vault.state = 0;
}

/// His joints' poses at the vault's t (0 to 1): one turn forward about the sword hand, pushed up, legs tucked; the
/// sword hand keeps its place and turn.
void VaultPose(RCtx* ctx, float t) {
    t = std::clamp(t, 0.0f, 1.0f);
    const float eased = t * t * (3.0f - 2.0f * t), bow = std::sin(3.14159265f * t);
    float turn[4], q[4], v[3], r[3];
    QuatAxis(1.0f, 0.0f, 0.0f, 6.2831853f * eased, turn);
    // the hips: turned about the hand, and up
    const int h = vault.hips;
    QuatMul(turn, vault.q[h], q);
    for (int k = 0; k < 3; ++k) v[k] = vault.p[h][k] - vault.pivot[k];
    QuatTurn(turn, v, r);
    const u32 eh = vault.kept + static_cast<u32>(h) * KEPT_SIZE;
    for (int k = 0; k < 4; ++k) WriteF32(ctx, eh + KEPT_TURN + 4 * k, q[k]);
    for (int k = 0; k < 3; ++k) WriteF32(ctx, eh + KEPT_PLACE + 4 * k, vault.pivot[k] + r[k] + (k == 1 ? kVaultLift * bow : 0.0f));
    // the sword hand: its turn in the model, from its own to upright in the vault's first quarter and back in its last
    // (the blade stays in the ground: it turns about the hand), against its forearm turned with the body
    // (forearm* turn* target)
    float u = std::min({1.0f, t / 0.25f, (1.0f - t) / 0.25f});
    u = u * u * (3.0f - 2.0f * u);
    float target[4];
    QuatSlerp(vault.hand_turn, vault.upright, u, target);
    const float fc[4] = {-vault.forearm[0], -vault.forearm[1], -vault.forearm[2], vault.forearm[3]};
    const float tc[4] = {-turn[0], -turn[1], -turn[2], turn[3]};
    float a[4], c[4];
    QuatMul(fc, tc, a);
    QuatMul(a, target, c);
    const u32 ehand = vault.kept + static_cast<u32>(vault.hand) * KEPT_SIZE;
    for (int k = 0; k < 4; ++k) WriteF32(ctx, ehand + KEPT_TURN + 4 * k, c[k]);
    // the legs tucked: thighs up, shins back
    for (int l = 0; l < 4; ++l) {
        const int j = vault.legs[l];
        if (j < 0) continue;
        const bool shin = l == 1 || l == 3;
        QuatAxis(1.0f, 0.0f, 0.0f, (shin ? kVaultKnee : -0.8f * kVaultKnee) * bow, turn);
        QuatMul(vault.q[j], turn, q);
        for (int k = 0; k < 4; ++k) WriteF32(ctx, vault.kept + static_cast<u32>(j) * KEPT_SIZE + KEPT_TURN + 4 * k, q[k]);
    }
    const u32 second = vault.hunter + MODEL_MOTIONS + MOTION_SIZE;
    WriteF32(ctx, second + MOTION_BLEND_LEFT, LEGS_HOLD_FRAMES);  // (shown whole while it lasts)
    WriteF32(ctx, second + MOTION_HELD, 1.0f);
}

/// (128) His joints at the handspring's t (0 to 1), in the kept poses; how far forward his place is to be by now.
float VaultSpring(RCtx* ctx, float t) {
    t = std::clamp(t, 0.0f, 1.0f);
    const u32 count = vault.count;
    static float lq[256][4], lp[256][3], mq[256][4], mp[256][3];
    std::memcpy(lq, vault.q, sizeof(float) * 4 * count);
    std::memcpy(lp, vault.p, sizeof(float) * 3 * count);
    const int* n = vault.num;
    const float load = Phase(t, 0.0f, kLoadEnd), push = Phase(t, kLoadEnd, kPushEnd), swing = Phase(t, kLoadEnd, kLetGo);
    const float rel = Phase(t, kLetGo, kLand), land = Phase(t, kLand, 1.0f);
    const float over = std::sin(3.14159265f * Phase(t, kPushEnd, kLetGo));  // 1 over the top
    // the torso: one whole turn forward, most of it over the hilt, the rest in the air and the landing
    float torso[4], q[4];
    QuatAxis(1.0f, 0.0f, 0.0f, 6.2831853f * (0.80f * swing + 0.20f * rel), torso);
    QuatMul(torso, vault.q[n[HIPS]], q);
    QuatNorm(q);
    std::memcpy(lq[n[HIPS]], q, sizeof q);
    // the spine arched as he pushes, tucked over the top; the head tucked, eyes on the hilt
    const float bend = kSpineArch * push * (1.0f - over) + kSpineTuck * over;
    TurnLocal(lq[n[SPINE]], 1, 0, 0, bend);
    TurnLocal(lq[n[CHEST]], 1, 0, 0, 0.6f * bend);
    TurnLocal(lq[n[HEAD]], 1, 0, 0, kHeadTuck * over + 0.25f * load * (1.0f - push));
    // the shoulders shrug up as the arms take his weight overhead
    TurnLocal(lq[n[CLAVICLE_R]], 0, 0, 1, kShrug * push * (1.0f - rel));
    TurnLocal(lq[n[CLAVICLE_L]], 0, 0, 1, -kShrug * push * (1.0f - rel));
    // the legs: bent to load, tucked over the top, out to land, the knees taking his weight
    const float knee = kTuck * over + 0.6f * load * (1.0f - push) + kKneeLand * land * (1.0f - land) * 2.0f + 0.25f * rel * (1.0f - land);
    for (const u8 thigh : {THIGH_L, THIGH_R}) TurnLocal(lq[n[thigh]], 1, 0, 0, -0.8f * knee);
    for (const u8 shin : {SHIN_L, SHIN_R}) TurnLocal(lq[n[shin]], 1, 0, 0, knee);
    // his sword arm's shoulder: on a circle about the hand, behind to in front, its radius his arm's reach as he pushes
    const float a = vault.a0 + (-vault.a0 * kOver - vault.a0) * swing, reach = vault.l_up + vault.l_fo;
    const float r = vault.r0 + (reach - vault.r0) * push - (reach - vault.r0) * 0.35f * rel;
    // let go: on, up and forward, by his own momentum, then down
    const float sh_t[3] = {vault.pivot[0] + vault.side, vault.pivot[1] + r * std::cos(a) + kHop * std::sin(3.14159265f * rel) * (1.0f - land),
                           vault.pivot[2] + r * std::sin(a) + kCarry * Smooth(rel * 0.6f + land * 0.4f)};
    const float D = sh_t[2] - vault.sh0[2];
    // his place: nothing while the hand holds the hilt (the sword stays in the ground), all of D by the end
    const float travel = D * Phase(t, kLetGo, 1.0f);
    // the hips: the body hangs from that shoulder
    Forward(count, lq, lp, mq, mp);
    const int h = n[HIPS];
    const float* ph = vault.p[h];
    float hips[3];
    for (int k = 0; k < 3; ++k) {
        const float sh_now = mp[n[UPPER_ARM_R]][k] - mp[h][k] + ph[k];
        hips[k] = ph[k] + (sh_t[k] - sh_now) + (k == 1 ? -kSink * load * (1.0f - push) : 0.0f);
        hips[k] = hips[k] * (1.0f - land) + (ph[k] + (k == 2 ? D : 0.0f)) * land;
    }
    hips[2] -= travel;  // (what his place has taken of it)
    std::memcpy(lp[h], hips, sizeof hips);
    Forward(count, lq, lp, mq, mp);
    // the sword hand on the hilt while held (the blade upright), then its own; the other hand on the grip
    const float held = 1.0f - rel;
    float u = Smooth(std::min({1.0f, t / 0.2f, std::max(0.0f, kLetGo - t) / 0.15f})), turn[4];
    QuatSlerp(vault.hand_turn, vault.upright, u, turn);
    float target[3];
    for (int k = 0; k < 3; ++k) target[k] = (vault.pivot[k] - (k == 2 ? travel : 0.0f)) * held + mp[n[SWORD_HAND]][k] * (1.0f - held);
    Reach(n[UPPER_ARM_R], n[FOREARM], n[SWORD_HAND], target, vault.l_up, vault.l_fo, held > 0.0f ? turn : nullptr, lq, mq, mp);
    Forward(count, lq, lp, mq, mp);
    float grip[3], blade[3];
    const float x[3] = {1, 0, 0};
    QuatTurn(mq[n[SWORD_HAND]], x, blade);
    for (int k = 0; k < 3; ++k) grip[k] = mp[n[SWORD_HAND]][k] - blade[k] * kGrip;
    Reach(n[UPPER_ARM_L], n[FOREARM_L], n[HAND_L], grip, vault.l_up2, vault.l_fo2, nullptr, lq, mq, mp);
    // into the kept poses (the game makes the joints' matrices from them)
    for (u32 i = 0; i < count; ++i) {
        const u32 e = vault.kept + i * KEPT_SIZE;
        for (int k = 0; k < 4; ++k) WriteF32(ctx, e + KEPT_TURN + 4 * k, lq[i][k]);
        for (int k = 0; k < 3; ++k) WriteF32(ctx, e + KEPT_PLACE + 4 * k, lp[i][k]);
    }
    const u32 second = vault.hunter + MODEL_MOTIONS + MOTION_SIZE;
    WriteF32(ctx, second + MOTION_BLEND_LEFT, LEGS_HOLD_FRAMES);
    WriteF32(ctx, second + MOTION_HELD, 1.0f);
    return travel;
}

bool VaultStart(RCtx* ctx, u32 hunter, float held) {
    u32 count = 0, list = 0, kept = 0;
    if (const char* why = VaultMissing(ctx, hunter, &count, &list, &kept)) {
        LogInfo("cadena: no vault: {}", why);
        return false;
    }
    vault.hips = vault.hand = -1;
    for (int& l : vault.legs) l = -1;
    for (int& j : vault.num) j = -1;
    int* parent = vault.parent;
    float mq[256][4], mp[256][3];  // the model's own space
    for (u32 i = 0; i < count; ++i) {
        const u32 j = list + i * JOINT_SIZE;
        const u8 number = rd8(ctx, j + JOINT_NUMBER), up = rd8(ctx, j + JOINT_PARENT);
        parent[i] = up == 0xff ? -1 : up;
        if (parent[i] >= static_cast<int>(i)) {
            LogInfo("cadena: no vault: joint {} hangs from a later one ({})", i, parent[i]);
            return false;
        }
        for (int k = 0; k < 4; ++k) vault.q[i][k] = ReadF32(ctx, j + JOINT_TURN + 4 * k);
        for (int k = 0; k < 3; ++k) vault.p[i][k] = ReadF32(ctx, j + JOINT_PLACE + 4 * k);
        const float n = std::sqrt(vault.q[i][0] * vault.q[i][0] + vault.q[i][1] * vault.q[i][1] + vault.q[i][2] * vault.q[i][2] +
                                  vault.q[i][3] * vault.q[i][3]);
        if (!std::isfinite(n + vault.p[i][0] + vault.p[i][1] + vault.p[i][2]) || n < 0.5f || n > 1.5f) {
            LogInfo("cadena: no vault: joint {}'s pose is not one", i);
            return false;
        }
        for (float& c : vault.q[i]) c /= n;
        if (number < 20 && vault.num[number] < 0) vault.num[number] = static_cast<int>(i);
        if (number == HIPS && vault.hips < 0) vault.hips = static_cast<int>(i);
        else if (number == SWORD_HAND && vault.hand < 0) vault.hand = static_cast<int>(i);
        else if (number == THIGH_L) vault.legs[0] = static_cast<int>(i);
        else if (number == SHIN_L) vault.legs[1] = static_cast<int>(i);
        else if (number == THIGH_R) vault.legs[2] = static_cast<int>(i);
        else if (number == SHIN_R) vault.legs[3] = static_cast<int>(i);
        // his pose in the model's own space, parent first
        if (parent[i] < 0) {
            std::memcpy(mq[i], vault.q[i], sizeof mq[i]);
            std::memcpy(mp[i], vault.p[i], sizeof mp[i]);
        } else {
            const int u = parent[i];
            float r[3];
            QuatMul(mq[u], vault.q[i], mq[i]);
            QuatTurn(mq[u], vault.p[i], r);
            for (int k = 0; k < 3; ++k) mp[i][k] = mp[u][k] + r[k];
        }
    }
    if (vault.hips < 0 || vault.hand < 0 || parent[vault.hips] >= 0 || parent[vault.hand] < 0) {
        LogInfo("cadena: no vault: his hips ({}) or his sword hand ({}) are not as the motions know them", vault.hips, vault.hand);
        return false;
    }
    std::memcpy(vault.pivot, mp[vault.hand], sizeof vault.pivot);
    {   // (128) the handspring's joints: each arm a chain of its own, and what the body turns
        const int* m = vault.num;
        auto from = [&](u8 child, u8 up) { return m[child] >= 0 && m[up] >= 0 && parent[m[child]] == m[up]; };
        vault.spring = from(FOREARM, UPPER_ARM_R) && from(SWORD_HAND, FOREARM) && from(FOREARM_L, UPPER_ARM_L) &&
                       from(HAND_L, FOREARM_L) && m[UPPER_ARM_R] >= 0 && parent[m[UPPER_ARM_R]] >= 0 &&
                       m[UPPER_ARM_L] >= 0 && parent[m[UPPER_ARM_L]] >= 0 && m[SPINE] >= 0 && m[CHEST] >= 0 &&
                       m[HEAD] >= 0 && m[CLAVICLE_R] >= 0 && m[CLAVICLE_L] >= 0 && m[HIPS] == vault.hips &&
                       m[THIGH_L] >= 0 && m[SHIN_L] >= 0 && m[THIGH_R] >= 0 && m[SHIN_R] >= 0;
        if (vault.spring) {
            vault.l_up = Length(vault.p[m[FOREARM]]), vault.l_fo = Length(vault.p[m[SWORD_HAND]]);
            vault.l_up2 = Length(vault.p[m[FOREARM_L]]), vault.l_fo2 = Length(vault.p[m[HAND_L]]);
            std::memcpy(vault.sh0, mp[m[UPPER_ARM_R]], sizeof vault.sh0);
            const float rel[3] = {vault.sh0[0] - vault.pivot[0], vault.sh0[1] - vault.pivot[1], vault.sh0[2] - vault.pivot[2]};
            vault.r0 = std::hypot(rel[1], rel[2]), vault.a0 = std::atan2(rel[2], rel[1]), vault.side = rel[0];
            vault.spring = vault.l_up > 1.0f && vault.l_fo > 1.0f && vault.l_up2 > 1.0f && vault.l_fo2 > 1.0f;
        }
        LogInfo("cadena: the vault: {} (arms {:.0f}+{:.0f}, shoulder {:.0f} from the hand at {:.0f} degrees)",
                vault.spring ? "the handspring" : "127's turn (the arms are not as the motions know them)", vault.l_up,
                vault.l_fo, vault.r0, vault.a0 * 57.29578f);
    }
    std::memcpy(vault.forearm, mq[parent[vault.hand]], sizeof vault.forearm);
    std::memcpy(vault.hand_turn, mq[vault.hand], sizeof vault.hand_turn);
    {   // upright: the least turn that brings the blade (the hand's x) straight down
        const float x[3] = {1.0f, 0.0f, 0.0f};
        float blade[3];
        QuatTurn(vault.hand_turn, x, blade);
        const float cx = blade[2], cz = -blade[0];  // the axis: blade x (0, -1, 0)
        const float sn = std::sqrt(cx * cx + cz * cz), cs = -blade[1];
        float align[4] = {0.0f, 0.0f, 0.0f, 1.0f};
        if (sn > 1e-5f) QuatAxis(cx / sn, 0.0f, cz / sn, std::atan2(sn, cs), align);
        QuatMul(align, vault.hand_turn, vault.upright);
    }
    // the second motion: weightless, with no track of it laid over his pose; every joint kept as it is now
    const u32 second = hunter + MODEL_MOTIONS + MOTION_SIZE;
    const u32 taken = CallGameFloats(ctx, FN_MODEL_SET_MOTION, {hunter, 1, MOTION_STRONG_SLASH, MOTION_NO_PLACE}, {0.0f, 0.0f, 1.0f});
    WriteF32(ctx, second + MOTION_WEIGHT, 0.0f);
    vault.state = 1, vault.hunter = hunter, vault.count = count, vault.list = list, vault.kept = kept;
    vault.frames = 0, vault.step = 0, vault.held = held, vault.travel = 0.0f;
    if (taken == 0 || rd16(ctx, second + MOTION_NUMBER) != MOTION_STRONG_SLASH) {
        LogInfo("cadena: no vault: the model did not take the second motion");
        VaultStop(ctx);
        return false;
    }
    CallGame(ctx, FN_MODEL_TAKE_IN, {hunter});
    const u32 records = rd32(ctx, second + MOTION_RECORDS);
    if (!HeapPointer(records)) {
        LogInfo("cadena: no vault: the second motion has no records");
        VaultStop(ctx);
        return false;
    }
    WriteF32(ctx, second + MOTION_PLACE_WEIGHT, 0.0f);
    WriteF32(ctx, second + MOTION_TURN_WEIGHT, 0.0f);
    for (u32 i = 0; i < count; ++i) {
        wr32(ctx, records + i * RECORD_SIZE + RECORD_TRACKS, 0);
        const u32 j = list + i * JOINT_SIZE, e = kept + i * KEPT_SIZE;
        for (u32 k = 0; k < 16; k += 4) wr32(ctx, e + KEPT_TURN + k, rd32(ctx, j + JOINT_TURN + k));
        for (u32 k = 0; k < 12; k += 4) wr32(ctx, e + KEPT_PLACE + k, rd32(ctx, j + JOINT_PLACE + k));
        for (u32 k = 0; k < 12; k += 4) wr32(ctx, e + KEPT_SCALE + k, rd32(ctx, j + JOINT_SCALE + k));
        wr32(ctx, e, 1);
    }
    wr16(ctx, second + MOTION_STATE, rd16(ctx, second + MOTION_STATE) | MOTION_BLENDING);
    WriteF32(ctx, second + MOTION_BLEND_TOTAL, LEGS_HOLD_FRAMES);
    WriteF32(ctx, second + MOTION_BLEND_LEFT, LEGS_HOLD_FRAMES);
    WriteF32(ctx, second + MOTION_HELD, 1.0f);
    LogInfo("cadena: the vault begins: {} joints, hips {}, sword hand {} at {:.0f} {:.0f} {:.0f} (the model's own space)",
            count, vault.hips, vault.hand, vault.pivot[0], vault.pivot[1], vault.pivot[2]);
    return true;
}

/// The vault's end: every joint back into the game's motion over kVaultRelease frames.
void VaultLetGo(RCtx* ctx) {
    if (vault.state != 1) return;
    const u32 second = vault.hunter + MODEL_MOTIONS + MOTION_SIZE;
    if (rd16(ctx, second + MOTION_NUMBER) != MOTION_STRONG_SLASH) {
        VaultStop(ctx);
        return;
    }
    if (!vault.spring) VaultPose(ctx, 1.0f);  // (where it began; the handspring's last pose is its landing)
    WriteF32(ctx, second + MOTION_BLEND_TOTAL, kVaultRelease);
    WriteF32(ctx, second + MOTION_BLEND_LEFT, kVaultRelease);
    vault.state = 2, vault.frames = 0;
}

void SetLevel(RCtx* ctx, u32 hunter, int level) {
    if (level < 0 || !P().GuestMapped(hunter + ZaxVivos::HUNTER_WORK, 4)) return;
    const u32 work = rd32(ctx, hunter + ZaxVivos::HUNTER_WORK);
    if (HeapPointer(work) && P().GuestMapped(work + WORK_CHARGE_LEVEL, 1)) wr8(ctx, work + WORK_CHARGE_LEVEL, static_cast<u8>(level));
}

void Strike3() {
    impact_used.store(false, std::memory_order_relaxed);
    struck_ns.store(Now(), std::memory_order_relaxed);
    struck.store(3, std::memory_order_relaxed);
}

/// The pad's update (hooks.cpp's MhPadUpdate, after the game's: before the hunter's update). (126b) The strong charge
/// as soon as the slash's blow has landed; (127) the absolute's fall, vault and heavy fall, by the first motion's frame.
void PadStep(RCtx* ctx, u32) {
    if (vault.state == 2 && ++vault.frames > static_cast<int>(kVaultRelease) + 4) VaultStop(ctx);
    if (!on.load(std::memory_order_relaxed)) {
        if (vault.state != 0) VaultStop(ctx);
        abs_now = Abs::Idle;
        return;
    }
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    const bool ours = hunter != 0 && weapon == 0 && P().GuestMapped(hunter + ZaxVivos::HUNTER_STATE, 4);
    const u32 state = ours ? rd32(ctx, hunter + ZaxVivos::HUNTER_STATE) : 0;
    const bool weapon_act = ours && HeapPointer(state) && P().GuestMapped(state + ZaxVivos::STATE_ACT_NO, 2) &&
                            rd8(ctx, state + ZaxVivos::STATE_ACT_ST) == ACT_WEAPON;
    const u16 act = weapon_act ? rd16(ctx, state + ZaxVivos::STATE_ACT_NO) : 0xffff;
    const u32 first = hunter + MODEL_MOTIONS;
    const bool readable = weapon_act && P().GuestMapped(first + MOTION_FRAME, 8);
    const u16 motion = readable ? rd16(ctx, first + MOTION_NUMBER) : 0xffff;
    const bool taken = readable && (rd16(ctx, first + MOTION_STATE) & MOTION_MARKED) == 0;
    const float frame = readable ? ReadF32(ctx, first + MOTION_FRAME) : 0.0f;
    const bool slash_on = act == ACT_STRONG_SLASH && motion == MOTION_STRONG_SLASH && taken && std::isfinite(frame);
    if (vault.state == 1 && (!slash_on || vault.hunter != hunter || abs_now != Abs::Vault)) {
        LogInfo("cadena: the vault let go: the hunter is no longer in it (action {:02X})", act);
        VaultLetGo(ctx);
        abs_now = Abs::Idle;
    }
    switch (abs_now) {
    case Abs::First:
        if (!slash_on) {
            if (weapon_act && act != ACT_STRONG_SLASH) abs_now = Abs::Idle;
            return;
        }
        if (!abs_fell) {  // the fall at once: the sword over the head, then into the ground (the first, lighter hit)
            if (frame < kFallFrom) {
                WriteF32(ctx, first + MOTION_FRAME, kFallFrom);
                WriteF32(ctx, first + MOTION_FRAME + 4, kFallFrom);
            }
            abs_fell = true;
            LogInfo("cadena: the absolute: its first fall from frame {:.0f} (it was at {:.1f})", std::max(frame, kFallFrom), frame);
            return;
        }
        if (frame >= kPlantedFrame) {
            if (VaultStart(ctx, hunter, frame)) {
                abs_now = Abs::Vault, abs_at = frames;
            } else {  // no vault: the game's own slash, its blow the absolute's
                abs_now = Abs::Idle;
                Strike3();
            }
        }
        return;
    case Abs::Vault: {
        WriteF32(ctx, first + MOTION_FRAME, vault.held);  // (the slash waits while he vaults)
        WriteF32(ctx, first + MOTION_FRAME + 4, vault.held);
        ++vault.step;
        const float t = static_cast<float>(vault.step) / kVaultFrames;
        if (!vault.spring) {
            VaultPose(ctx, t);
        } else {
            // (128, Zax: «avanza por la física hacia adelante según el golpe fue») his place goes on where he faces,
            // as far as his body went past the hilt: the model's +z, the hunter's facing
            const float travel = VaultSpring(ctx, t), step = travel - vault.travel;
            vault.travel = travel;
            if (step != 0.0f && P().GuestMapped(state + kStatePlace, 12)) {
                const float f = static_cast<float>(rd16(ctx, hunter + kHunterFacing)) * 6.28318531f / 65536.0f;
                WriteF32(ctx, state + kStatePlace, ReadF32(ctx, state + kStatePlace) + step * std::sin(f));
                WriteF32(ctx, state + kStatePlace + 8, ReadF32(ctx, state + kStatePlace + 8) + step * std::cos(f));
            }
        }
        if (vault.step >= kVaultFrames) {  // he lands: the heavy fall
            VaultLetGo(ctx);
            SetLevel(ctx, hunter, abs_level);
            CallGame(ctx, FN_NEXT_ACTION, {hunter, ACT_WEAPON, ACT_STRONG_SLASH, 0});
            abs_now = Abs::Heavy, abs_at = frames;
            LogInfo("cadena: the vault lands: the heavy fall asked for");
        }
        return;
    }
    case Abs::Heavy:
        if (slash_on && frame < kPlantedFrame - 8.0f) {  // (the slash again, from its start)
            if (frame < kFallFrom) {
                WriteF32(ctx, first + MOTION_FRAME, kFallFrom);
                WriteF32(ctx, first + MOTION_FRAME + 4, kFallFrom);
            }
            abs_now = Abs::Idle;
            Strike3();
            LogInfo("cadena: the absolute: its heavy fall from frame {:.0f} (it was at {:.1f})", std::max(frame, kFallFrom), frame);
        } else if (frames - abs_at > 6) {
            abs_now = Abs::Idle;
            LogInfo("cadena: the absolute: the heavy fall did not come (action {:02X}, frame {:.1f})", act, frame);
        }
        return;
    case Abs::Idle: break;
    }
    if (!readable || !taken || !std::isfinite(frame)) return;
    // the strong charge as soon as the blow has landed, while the finger holds Ataque for it
    const int w = want.load(std::memory_order_relaxed);
    if (w <= 0 || turned_early || abs_now != Abs::Idle) return;
    int step = 0;
    if ((act == 0x1a || act == 0x1b || act == 0x1c) && motion == MOTION_CHARGED_SLASH && frame >= kTurnChargedFrame) step = 3;
    if (step == 0) return;
    CallGame(ctx, FN_NEXT_ACTION, {hunter, ACT_WEAPON, ACT_STRONG_CHARGE, 0});
    turned_early = true;
    chain_step = step, after_step = 0;
    want.store(0, std::memory_order_relaxed);
    LogInfo("cadena: the strong charge for step {} as the slash {:02X} landed (frame {:.0f})", step, act, frame);
}

void Frame(RCtx* ctx) {
    Drive(ctx);
    int level = 0;
    if (on.load(std::memory_order_relaxed)) {
        WeaponLive w;
        {
            std::lock_guard lock(ZaxVivos::weapon_mutex);
            w = ZaxVivos::weapon_shared;
        }
        const int h = held.load(std::memory_order_relaxed);
        if (w.known && w.weapon == 0 && h > 0) {
            if (h == 3 && w.charge >= 1) level = 4;
            else if (w.charge >= 1 && w.charge <= 3) level = w.charge;
        }
    }
    glow.store(level, std::memory_order_relaxed);
    {
        float p[3]{};
        bool known = false;
        int weapon = -1;
        if (level > 0) {
            const u32 hunter = LocalHunter(ctx, &weapon);
            if (hunter != 0 && weapon == 0 && P().GuestMapped(hunter + HUNTER_CENTER, 12)) {
                for (int k = 0; k < 3; ++k) p[k] = ReadF32(ctx, hunter + HUNTER_CENTER + 4 * k);
                known = std::isfinite(p[0] + p[1] + p[2]) && std::fabs(p[0]) < 1e6f && std::fabs(p[1]) < 1e6f &&
                        std::fabs(p[2]) < 1e6f;
            }
        }
        std::lock_guard lock(center_mutex);
        std::memcpy(center, p, sizeof center);
        center_known = known;
    }
    if (pause_now.exchange(false, std::memory_order_relaxed)) {
        std::this_thread::sleep_for(std::chrono::milliseconds(kImpactMs));
    }
}

}  // namespace ZaxCadena
