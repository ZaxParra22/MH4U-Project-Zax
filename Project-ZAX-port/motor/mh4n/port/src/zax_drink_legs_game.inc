// The hunter's motions as the port reaches them, for the legs that walk while he drinks (MH4U-project Zax): the
// game's side of zax_drink_legs.h. Part of hooks.cpp (included in its unnamed namespace, before QolDrinkWalk): it uses
// that file's rd8/rd16/rd32/wr32, ReadF32/WriteF32, CallGame, HeapPointer, LogInfo, `options`, `frames`, STATE_MODE and
// STATE_MODE_ACTION. It is a file of its own so that the port's test of it (tests: prueba_piernas_juego.cpp) can run
// these very lines against the game's own code in a CPU emulator.

// The hunter's motions, written to the log as they change (read only; nothing of the game is changed). The hunter is
// a uModel (0xc78 of his 0xace0): eight uModel::Motion of 0x130 at +0x240, as many in use as [+0x234] says, each with
// the motion it plays (u16 +4: the list in the high byte, the number in the low one), its attributes (+0xc), where it
// is (+0x4c), its last frame (+0x54), its pace (+0x5c) and its two weights (+0x44, +0x60), as uModel::setMotion
// (0x957c4c, slot 28 of the class's functions) leaves them. The game's code says how they are played; which of them
// the hunter plays as he walks, runs and drinks is in the game's files, and these lines say it as it happens (what
// the legs that walk while he drinks stand on, when they do not): at most one each third of a second, and four
// hundred a run.
constexpr u32 MODEL_JOINTS = 0x220;
constexpr u32 MODEL_MOTIONS_USED = 0x234;
constexpr u32 MODEL_MOTIONS = 0x240;
constexpr u32 MOTION_SIZE = 0x130;
u64 motions_seen = 0;                     // the hunter's motions and action, folded, when the last line was written
u64 motions_logged_at = 0;
int motions_lines = 0;

void LogHunterMotions(RCtx* ctx, u32 hunter, u32 state, const ZaxDrinkWalk::Frame& f) {
    if (!f.hunting || motions_lines >= 400) {
        return;
    }
    const u32 used = std::min<u32>(rd32(ctx, hunter + MODEL_MOTIONS_USED), 8);
    const u8 mode = rd8(ctx, state + STATE_MODE);
    const u16 action = rd16(ctx, state + STATE_MODE_ACTION);
    u64 seen = (static_cast<u64>(used) << 56) ^ (static_cast<u64>(mode) << 48) ^ (static_cast<u64>(action) << 32);
    for (u32 i = 0; i < used; ++i) {
        seen = seen * 1099511628211ull + rd16(ctx, hunter + MODEL_MOTIONS + i * MOTION_SIZE + 4);
    }
    if (seen == motions_seen || (motions_lines > 0 && frames - motions_logged_at < 20)) {
        return;
    }
    motions_seen = seen;
    motions_logged_at = frames;
    ++motions_lines;
    std::string line = fmt::format("qol: motions: {} in use, {} joints; mode {} action {:#x}{}{}{}{}", used,
                                   rd32(ctx, hunter + MODEL_JOINTS), mode, action, f.walking ? ", free to walk" : "",
                                   f.drinking ? ", drinking" : "", f.pad ? ", pad" : "", f.run ? ", R" : "");
    for (u32 i = 0; i < used; ++i) {
        const u32 m = hunter + MODEL_MOTIONS + i * MOTION_SIZE;
        const u16 no = rd16(ctx, m + 4);
        if (no == 0xffff) {
            line += fmt::format(" | {}: none", i);
            continue;
        }
        line += fmt::format(" | {}: {:#06x} flags {:#x} {:#x} attr {:#x} at {:.1f} of {:.0f} pace {:.2f} weights {:.2f} {:.2f}", i,
                            no, rd16(ctx, m + 6), rd16(ctx, m + 8), rd32(ctx, m + 0xc), ReadF32(ctx, m + 0x4c),
                            ReadF32(ctx, m + 0x54), ReadF32(ctx, m + 0x5c), ReadF32(ctx, m + 0x44), ReadF32(ctx, m + 0x60));
    }
    LogInfo("{}", line);
}

// -- The legs walk while he drinks and moves (MH4U-project Zax; zax_drink_legs.h) --
//
// What of the game this stands on, all of it read in the game's code (USA v1.3.0):
//  - the hunter is a uModel: its motions (uModel::Motion mMotion[8]) are at +0x240, mBlendNum of them in use (+0x234;
//    the hunter's class, uPlChar, asks for two in its constructor, 0x00b0c824). His actions set their motions through
//    0x00b07ad0 (from 0x00b0c6b0, 0x00b0c7c0 and 0x00b0c7e8, about a thousand calls): the first motion set, the
//    second cleared. The drink (mode 0, action 0x55: 0x00b57b2c) sets one motion, 0x206, as it starts, waits for it
//    to end, and goes on to the flex (0x57) the same way: so the game clears the second motion as the drink starts
//    and as it ends, and leaves it alone in between. The game plays a second motion itself through 0x00b0c7b0, called
//    from four functions (0x00b15b4c, 0x00b1dbdc, 0x00b3fbdc, 0x00b67de0; those read, of his running): another
//    motion over the run, its weight written every frame (by what they do, his lean as he turns);
//  - uModel::setMotion (0x00957c4c: model, which, motion, attributes; s0 the frames to blend in over, s1 the first
//    frame, s2 the pace; the slot at +0x70 of the class's functions, the model's own in every weapon's class) sets a
//    motion's number, attributes, pace and weight (1) and marks it (bit 1 of its state); the model's next motion
//    update (0x00957a28, from the hunter's, 0x00b075dc) builds the motion's records from its tracks (0x0095b108: 0x34
//    bytes a joint at the motion's +0x128; +0x30 says which tracks the joint has, 0 none) and clears the mark. The
//    game sets its own motions with the attributes 0 or 0x10000 (0x00b0549c), never with bit 0;
//  - that update lays each motion after the first over the pose (0x0095be00): only the joints whose record has tracks
//    are turned and placed its way, by the track's weight times the motion's (+0x48); and only the motions without
//    attribute bit 0 have a say in where the model itself goes (0x0095d120, by the weights at +0xe4 and +0xf4);
//  - a motion that was set is taken in by the model at its next update: 0x00957e5c, called first thing there when a
//    motion is marked, builds the records. QolDrinkLegs calls it right after setting the walk, so that the records
//    are cut down to the legs before the walk is ever laid over the pose;
//  - as a first motion is set with frames to blend in over, that function keeps every joint's pose of that moment
//    (the pose shown, whichever motions made it), and after each update the joints are blended from it by the
//    weight at the first motion's +0x60, which falls to 0 over those frames (0x0095bb00, from the hunter's update).
//    While that blend runs the hunter's update holds every motion of his at its frame, and as it ends brings them
//    all to the first one's (0x00b075dc). So the legs' walk is set from its first frame, where that changes nothing;
//  - a joint (uModel::Joint, 0xa8 bytes; mJoint at +0x224, +0x220 of them) has its matrix in the world at +8 (the y of
//    its place at +0x3c: 0x00960f48 makes it from the parent's), the joint it hangs from at +0x95, the number the
//    motions' tracks know it by at +0x97, and its mirror joint at +0x98 (uModel's setModel, 0x009611c0, fills them).
//  - (0.4.32) the pose kept of each joint as a motion is set is one entry a joint (0x38 bytes) of the list at the
//    model's +0xc00: the motion it is blended in for (0xffffffff none), then the turn, the place and the scale kept.
//    After each update a joint with an entry is brought towards it by the weight at that motion's +0x60 (0x0095bb00),
//    which the model's update makes from the frames left of the motion's blend (+0x44 of +0x40, 0x00957a28) and, when
//    none are left, clears, with the entries of that motion;
//  - (0.4.32) while a first motion blends in (the hunter's +0xd60 bit 15, which every action's motion sets), the
//    hunter's update pauses every motion of his (attribute 0x10: the model's update leaves a paused motion at its
//    frame) and, as the blend ends, writes the first motion's frame into every one of them (0x00b075dc).
// What is written, and only in a second motion this set itself (attribute bit 0 tells it from the game's own): its
// weight, its frame, the two weights of its tracks for the model's own place and turn (0x00958ef4, the model's place at
// a frame, counts them whatever the attributes), its "it ends" attribute, the track word of its records for the joints
// that are not of the lower body and, while the first motion blends in, its own blend (the frames left, their total and
// the weight they give) with the entries of the lower body's joints in the list of kept poses, which are made that
// motion's for those frames. Which joints are the legs and which motion is the walk are not taken from the game's
// files: both are seen as he walks (zax_drink_legs.h). No hook point is added: the code library is the same.
constexpr u32 MODEL_JOINT_LIST = 0x224;
constexpr u32 JOINT_SIZE = 0xa8, JOINT_WORLD_Y = 0x3c, JOINT_PARENT = 0x95, JOINT_NUMBER = 0x97, JOINT_MIRROR = 0x98;
constexpr u32 JOINT_TURN = 0x58, JOINT_SCALE = 0x68, JOINT_PLACE = 0x78;  // f32 x4, x3, x3: its pose against its parent, as shown
constexpr u32 MODEL_KEPT = 0xc00;          // the poses kept as motions were set: one entry a joint
constexpr u32 KEPT_SIZE = 0x38, KEPT_TURN = 0x08, KEPT_PLACE = 0x18, KEPT_SCALE = 0x28;  // (+0: the motion it is for)
constexpr u32 MOTION_NUMBER = 0x04;        // u16: the motion it plays (0xffff none)
constexpr u32 MOTION_STATE = 0x06;         // u16: bit 1 set and not yet taken in by the model's update; 0x100 blending in
constexpr u32 MOTION_ATTRIBUTES = 0x0c;    // u32: bit 0 no say in where the model goes, bit 2 it ends (it does not go round)
constexpr u32 MOTION_NO_PLACE = 0x0001, MOTION_ENDS = 0x0004;
constexpr u32 MOTION_BLEND_TOTAL = 0x40;   // f32: the frames it blends in over
constexpr u32 MOTION_BLEND_LEFT = 0x44;    // f32: and how many of them are left
constexpr u32 MOTION_WEIGHT = 0x48;        // f32: its weight over the motions before it
constexpr u32 MOTION_FRAME = 0x4c;         // f32: the frame it is at (the next update shows it), and at +0x50 the one before
constexpr u32 MOTION_HELD = 0x60;          // f32: while it blends in, the weight the pose from before it still has
constexpr u32 MOTION_LAST = 0x54;          // f32: its last frame
constexpr u32 MOTION_PACE = 0x5c;          // f32: frames of it a frame
constexpr u32 MOTION_PLACE_WEIGHT = 0xe4, MOTION_TURN_WEIGHT = 0xf4;  // f32: of its tracks for the model's place and turn
constexpr u32 MOTION_RECORDS = 0x128;      // its records, one a joint
constexpr u16 MOTION_MARKED = 0x0002, MOTION_BLENDING = 0x0100;
constexpr u32 RECORD_SIZE = 0x34, RECORD_TRACKS = 0x30;
constexpr u32 MODEL_SET_MOTION_SLOT = 0x70;
GameAddr FN_MODEL_SET_MOTION{0x00957c4c};
GameAddr FN_MODEL_TAKE_IN{0x00957e5c};     // (model): takes in the motions that were set (builds their records)
constexpr float LEGS_WALKING_PACE = 0.5f;  // place units a frame he has to cover for the frame to count as walking
constexpr int LEGS_TRIES = 3;              // times the legs are looked for in one hunter
constexpr int LEGS_LINES = 160;            // lines the legs write to the log in one run, at most
constexpr float LEGS_HOLD_FRAMES = 1.0e6f; // the blend the walk is given while the lower body is held (it never runs out)
bool drink_legs_usable = false;            // this code library has the function (Install)
ZaxDrinkLegs drink_legs;
ZaxDrinkLegs::Skeleton drink_legs_skeleton;
ZaxDrinkLegs::Legs drink_legs_found;
ZaxDrinkLegs::Loops drink_legs_loops;
u32 drink_legs_hunter = 0, drink_legs_joints = 0;  // whose skeleton and walks those are
u32 drink_legs_shape = 0;                          // and how his joints hang from each other (folded)
int drink_legs_tries = 0, drink_legs_lines = 0;
// (171) The hunter's walk and run with his weapon away, as two of Zax's logs name them («the hunter walks with motion
// 0x0004… 0x0026»): what the legs begin with until his own walking has been seen (ZaxDrinkLegs::Loops::Seed).
constexpr u16 LEGS_SEED_WALK = 0x0004, LEGS_SEED_RUN = 0x0026;
// (171) The legs found for a skeleton are kept for when the same one comes back (another hunt, another area: the game
// makes the hunter anew and they were looked for again each time, with a drink or two gliding meanwhile).
struct LegsKept {
    u32 joints = 0, shape = 0;
    ZaxDrinkLegs::Legs legs;
};
LegsKept drink_legs_kept[4];
int drink_legs_kept_next = 0;
float drink_legs_x = 0, drink_legs_z = 0;          // his place at the last frame (whether he really covers ground)
float drink_legs_walk_speed = 0.0f;  // (0.0.4) his walking speed, to tell the run from R held while walking
bool drink_legs_placed = false;
u64 drink_legs_strode_at = 0;                      // the last frame he covered ground by the game's own walking
bool drink_legs_drank = false;                     // he was drinking at the last frame
bool drink_legs_from_stride = false;               // this drink began as he walked, and its motion is still blending in
struct LegsStride {                                // his own walking at a frame: the first motion, where it was, its pace
    u64 at = 0;
    u16 motion = 0xffff;
    float frame = 0.0f, pace = 1.0f;
};
LegsStride drink_legs_strides[3];                  // the last frames of it (the newest first)
LegsStride drink_legs_stride;                      // the one this drink began on (0xffff: he stood)
u32 drink_legs_missing = 0;                        // the hunter whose second motion was last said not to be usable
bool drink_legs_told = false;                      // why the legs do not walk has been said in this drink
u32 drink_legs_said = 0xffffffff;                  // the walks last written to the log (with R, without)

template <typename... Args>
void LegsLog(fmt::format_string<Args...> format, Args&&... args) {
    if (drink_legs_lines < LEGS_LINES) {
        ++drink_legs_lines;
        LogInfo("qol: legs: {}", fmt::format(format, std::forward<Args>(args)...));
    }
}

/// CallGame for a function with float arguments too (s0 on); the caller's float registers are kept as well.
u32 CallGameFloats(RCtx* ctx, u32 function, std::initializer_list<u32> args, std::initializer_list<float> floats) {
    const auto kept = ctx->f;
    const u32 fpscr = ctx->fpscr;
    int i = 0;
    for (const float v : floats) {
        ctx->f.s[i++] = v;
    }
    const u32 result = CallGame(ctx, function, args);
    ctx->f = kept;
    ctx->fpscr = fpscr;
    return result;
}

/// The hunter's second motion in the game's memory, as zax_drink_legs.h asks for it.
struct LegsGame final : ZaxDrinkLegs::Game {
    RCtx* ctx;
    u32 hunter, motion, joints;
    int turned = 0;  // (KeepOnly's answer, for the log)
    LegsGame(RCtx* c, u32 h, u32 n) : ctx(c), hunter(h), motion(h + MODEL_MOTIONS + MOTION_SIZE), joints(n) {}
    std::uint16_t Playing() override { return static_cast<std::uint16_t>(rd16(ctx, motion + MOTION_NUMBER)); }
    bool Mine() override { return (rd32(ctx, motion + MOTION_ATTRIBUTES) & MOTION_NO_PLACE) != 0; }
    bool SetUp() override { return (rd16(ctx, motion + MOTION_STATE) & MOTION_MARKED) == 0; }
    bool Start(std::uint16_t number, float pace, float first, float blend) override {
        // (attribute bit 0: where the hunter goes stays the drink's and the steps')
        const u32 taken = CallGameFloats(ctx, FN_MODEL_SET_MOTION, {hunter, 1, number, MOTION_NO_PLACE}, {blend, first, pace});
        // (no weight while the model takes it in, unless it is to blend in from the pose shown: the game keeps that
        // pose only for a motion that has weight)
        WriteF32(ctx, motion + MOTION_WEIGHT, blend > 0.0f ? 1.0f : 0.0f);
        if (taken == 0 || rd16(ctx, motion + MOTION_NUMBER) != number) {
            return false;
        }
        CallGame(ctx, FN_MODEL_TAKE_IN, {hunter});  // (as the model's update would, first thing: the records, now)
        return true;
    }
    void Stop() override { CallGameFloats(ctx, FN_MODEL_SET_MOTION, {hunter, 1, 0xffff, 0}, {0.0f, 0.0f, 1.0f}); }
    int KeepOnly(const std::bitset<ZaxDrinkLegs::kJoints>& lower, const std::bitset<ZaxDrinkLegs::kJoints>& legs) override {
        const u32 records = rd32(ctx, motion + MOTION_RECORDS);
        if (!HeapPointer(records)) {
            return -1;
        }
        const u32 kept = rd32(ctx, hunter + MODEL_KEPT);
        turned = 0;
        for (u32 i = 0; i < joints; ++i) {
            const u32 tracks = records + i * RECORD_SIZE + RECORD_TRACKS;
            if (legs[i]) {
                turned += static_cast<int>(rd32(ctx, tracks) & 1);  // (bit 0: a track that turns the joint)
            }
            if (!lower[i]) {
                wr32(ctx, tracks, 0);
                // (a pose the model kept of this joint for the walk, set with a blend: the walk has no say in it)
                if (HeapPointer(kept) && rd32(ctx, kept + i * KEPT_SIZE) == 1) {
                    wr32(ctx, kept + i * KEPT_SIZE, 0xffffffff);
                }
            }
        }
        WriteF32(ctx, motion + MOTION_PLACE_WEIGHT, 0.0f);
        WriteF32(ctx, motion + MOTION_TURN_WEIGHT, 0.0f);
        // (a walk the game sets again at each stride ends by itself: here it goes round, from its last frame to its first)
        wr32(ctx, motion + MOTION_ATTRIBUTES, rd32(ctx, motion + MOTION_ATTRIBUTES) & ~MOTION_ENDS);
        return turned;
    }
    void Weight(float weight) override { WriteF32(ctx, motion + MOTION_WEIGHT, weight); }
    float Frame() override { return ReadF32(ctx, motion + MOTION_FRAME); }
    void Frame(float frame) override {
        WriteF32(ctx, motion + MOTION_FRAME, frame);
        WriteF32(ctx, motion + MOTION_FRAME + 4, frame);
    }
    float Last() override { return ReadF32(ctx, motion + MOTION_LAST); }
    void Hold(const std::bitset<ZaxDrinkLegs::kJoints>& lower) override {
        const u32 kept = rd32(ctx, hunter + MODEL_KEPT), list = rd32(ctx, hunter + MODEL_JOINT_LIST);
        if (!HeapPointer(kept) || !HeapPointer(list)) {
            return;
        }
        for (u32 i = 0; i < joints; ++i) {
            if (!lower[i]) {
                continue;
            }
            const u32 entry = kept + i * KEPT_SIZE, owner = rd32(ctx, entry);
            if (owner == 1) {  // (held already)
                continue;
            }
            if (owner != 0) {  // (the game kept no pose of this joint as it set the first motion: the one last shown)
                const u32 joint = list + i * JOINT_SIZE;
                for (u32 k = 0; k < 16; k += 4) wr32(ctx, entry + KEPT_TURN + k, rd32(ctx, joint + JOINT_TURN + k));
                for (u32 k = 0; k < 12; k += 4) wr32(ctx, entry + KEPT_PLACE + k, rd32(ctx, joint + JOINT_PLACE + k));
                for (u32 k = 0; k < 12; k += 4) wr32(ctx, entry + KEPT_SCALE + k, rd32(ctx, joint + JOINT_SCALE + k));
            }
            wr32(ctx, entry, 1);  // (the walk's now: shown by the walk's own blend weight, not the first motion's)
        }
        // The walk "blends in" for as long as this is asked: with nearly all of its frames left, the pose kept is
        // shown whole (0x00957a28 makes the weight from the frames left of the total; 0x0095bb00 shows it).
        wr16(ctx, motion + MOTION_STATE, rd16(ctx, motion + MOTION_STATE) | MOTION_BLENDING);
        WriteF32(ctx, motion + MOTION_BLEND_TOTAL, LEGS_HOLD_FRAMES);
        WriteF32(ctx, motion + MOTION_BLEND_LEFT, LEGS_HOLD_FRAMES);
        WriteF32(ctx, motion + MOTION_HELD, 1.0f);
    }
    void Release(const std::bitset<ZaxDrinkLegs::kJoints>& lower) override {
        const u32 kept = rd32(ctx, hunter + MODEL_KEPT);
        for (u32 i = 0; i < joints && HeapPointer(kept); ++i) {
            if (lower[i] && rd32(ctx, kept + i * KEPT_SIZE) == 1) {
                wr32(ctx, kept + i * KEPT_SIZE, 0xffffffff);
            }
        }
        wr16(ctx, motion + MOTION_STATE, rd16(ctx, motion + MOTION_STATE) & ~MOTION_BLENDING);
        WriteF32(ctx, motion + MOTION_BLEND_TOTAL, 0.0f);
        WriteF32(ctx, motion + MOTION_BLEND_LEFT, 0.0f);
        WriteF32(ctx, motion + MOTION_HELD, 0.0f);
    }
};

/// Why the hunter's second motion is not there to use, or nullptr when it is: the game's functions in this library, the
/// model's own setMotion in his class, two motions in use, records for the second, and joints.
const char* LegsMissing(RCtx* ctx, u32 hunter, u32* count, u32* list) {
    *count = rd32(ctx, hunter + MODEL_JOINTS);
    *list = rd32(ctx, hunter + MODEL_JOINT_LIST);
    if (!drink_legs_usable) {
        return "this code library has not the game's functions for it";  // (Install has said which)
    }
    if (rd32(ctx, hunter + MODEL_MOTIONS_USED) < 2) {
        return "his model plays one motion only";
    }
    if (*count < 12 || *count >= 255 || !HeapPointer(*list)) {
        return "his model has too few or too many joints";
    }
    if (!HeapPointer(rd32(ctx, hunter + MODEL_MOTIONS + MOTION_SIZE + MOTION_RECORDS))) {
        return "his second motion has no records";
    }
    const u32 functions = rd32(ctx, hunter);
    if (!HeapPointer(functions) && (functions < 0x00100000 || functions >= 0x08000000 || (functions & 3) != 0)) {
        return "his class is not where a class of the game is";
    }
    if (rd32(ctx, functions + MODEL_SET_MOTION_SLOT) != FN_MODEL_SET_MOTION) {
        return "his class sets its motions in a way of its own";
    }
    return nullptr;
}

void LegsSay(ZaxDrinkLegs::Now now, const LegsGame& game) {
    using Now = ZaxDrinkLegs::Now;
    switch (now) {
    case Now::Nothing: break;
    case Now::Started:
    case Now::Retaken:
        LegsLog("walking: the walk {:#06x} set as the hunter's second motion{}; {} of the legs' {} joints have a track in it "
                "(the lower body is {} joints)",
                drink_legs.Motion(),
                now == Now::Retaken ? fmt::format(" again, from frame {:.1f} (the game set his first motion again)", drink_legs.StartedAt())
                : drink_legs.Weight() >= 1.0f ? fmt::format(", from frame {:.1f} of his own stride{}", drink_legs.StartedAt(),
                                                            drink_legs.Holding() ? ", held while the drink blends in" : "")
                                              : std::string(", from its first frame"),
                game.turned, drink_legs_found.count, drink_legs_found.count + drink_legs_found.above);
        break;
    case Now::Ended: LegsLog("let go after {:.0f} frames of walking", drink_legs.Frames()); break;
    case Now::Taken:
        LegsLog("the game set the second motion itself after {:.0f} frames of walking (a new action: now {:#06x})",
                drink_legs.Frames(), rd16(game.ctx, game.motion + MOTION_NUMBER));
        break;
    case Now::NotTaken: LegsLog("the game did not take {:#06x} as a second motion; not asked for again", drink_legs.Motion()); break;
    case Now::NotBuilt: LegsLog("the model did not take the second motion in; let go"); break;
    case Now::NoLegs:
        LegsLog("{:#06x} turns only {} of the legs' joints; not used", drink_legs.Motion(), game.turned);
        break;
    }
}

/// Once a frame, before the hunter's update, with what QolDrinkWalk read (`stepped`: this frame's step was taken).
void QolDrinkLegs(RCtx* ctx, u32 hunter, const ZaxDrinkWalk::Frame& f, bool stepped) {
    u32 count = 0, list = 0;
    ZaxDrinkLegs::Tick t;
    const char* const missing = LegsMissing(ctx, hunter, &count, &list);
    t.there = missing == nullptr;
    if (!t.there) {
        if (drink_legs_usable && f.hunting && hunter != drink_legs_missing) {  // (once a hunter)
            drink_legs_missing = hunter;
            LegsLog("the hunter's second motion cannot be used: {} (he glides as he drinks)", missing);
        }
        drink_legs_placed = false;
        drink_legs_loops.Rest();
        drink_legs.Forget();
        return;
    }
    const u32 first = hunter + MODEL_MOTIONS;
    std::uint8_t parent[ZaxDrinkLegs::kJoints], mirror[ZaxDrinkLegs::kJoints];
    u32 shape = 2166136261u;  // (which joint each hangs from, its mirror and its number: another skeleton, another shape)
    for (u32 i = 0; i < count; ++i) {
        const u32 joint = list + i * JOINT_SIZE;
        parent[i] = static_cast<std::uint8_t>(rd8(ctx, joint + JOINT_PARENT));
        mirror[i] = static_cast<std::uint8_t>(rd8(ctx, joint + JOINT_MIRROR));
        shape = (shape ^ (parent[i] | static_cast<u32>(mirror[i]) << 8 | rd8(ctx, joint + JOINT_NUMBER) << 16)) * 16777619u;
    }
    const auto start_skeleton = [&] { drink_legs_skeleton.Start(static_cast<int>(count), parent, mirror); };
    // another hunter (or another one where he was): his own skeleton and walks
    if (hunter != drink_legs_hunter || count != drink_legs_joints || shape != drink_legs_shape) {
        drink_legs_hunter = hunter, drink_legs_joints = count, drink_legs_shape = shape;
        drink_legs_found = {};
        drink_legs_tries = 0;
        drink_legs_loops.Forget();
        drink_legs_walk_speed = 0.0f;
        drink_legs_loops.Seed(false, LEGS_SEED_WALK, 1.0f);  // (171: the first drink walks; his own walk takes over)
        drink_legs_loops.Seed(true, LEGS_SEED_RUN, 1.0f);
        drink_legs_placed = false;
        start_skeleton();
        for (const LegsKept& kept : drink_legs_kept) {  // (171: a skeleton seen before keeps its legs)
            if (kept.legs.found && kept.joints == count && kept.shape == shape) {
                drink_legs_found = kept.legs;
                LegsLog("the legs of this skeleton ({} joints) are known from before", count);
                break;
            }
        }
    }
    // the game's own walking: which motion it is, and how the skeleton stands in it
    bool counted = false;
    if (f.hunting && f.walking && f.pad && !f.drinking && drink_legs_placed && f.delta >= 0.05f && f.delta <= 8.0f) {
        const float dx = f.x - drink_legs_x, dz = f.z - drink_legs_z;
        const float speed = std::sqrt(dx * dx + dz * dz) / f.delta;
        if (speed >= LEGS_WALKING_PACE) {
            // (0.0.4, Zax: «la animación de beber corriendo está rota»; his log: «with R held with 0x0004», the walk)
            // R held while he only walks (weapon out, no stamina) taught the walk as the run: the run's motion is
            // learned only from frames clearly faster than his walk
            const bool run = f.run && (drink_legs_walk_speed <= 0.0f || speed > drink_legs_walk_speed * 1.3f);
            if (!run) drink_legs_walk_speed = drink_legs_walk_speed <= 0.0f ? speed : drink_legs_walk_speed + (speed - drink_legs_walk_speed) * 0.1f;
            drink_legs_strode_at = frames;
            // (the frame his walk is at now is the one this update shows: kept with the two before it)
            drink_legs_strides[2] = drink_legs_strides[1];
            drink_legs_strides[1] = drink_legs_strides[0];
            drink_legs_strides[0] = {frames, static_cast<u16>(rd16(ctx, first + MOTION_NUMBER)), ReadF32(ctx, first + MOTION_FRAME),
                                     ReadF32(ctx, first + MOTION_PACE)};
            counted = drink_legs_loops.Watch(run, static_cast<std::uint16_t>(rd16(ctx, first + MOTION_NUMBER)),
                                             rd32(ctx, first + MOTION_ATTRIBUTES), ReadF32(ctx, first + MOTION_PACE),
                                             ReadF32(ctx, first + MOTION_LAST), f.delta);
        }
    }
    if (!counted && !(f.hunting && f.walking && f.pad && !f.drinking)) {
        drink_legs_loops.Rest();
    }
    drink_legs_x = f.x, drink_legs_z = f.z;
    drink_legs_placed = true;
    const u32 walks = static_cast<u32>(drink_legs_loops.Get(false).motion) << 16 | drink_legs_loops.Get(true).motion;
    if (walks != drink_legs_said) {
        drink_legs_said = walks;
        const ZaxDrinkLegs::Loop walk = drink_legs_loops.Get(false), run = drink_legs_loops.Get(true);
        if (walk.motion != 0xffff) {
            LegsLog("the hunter walks with motion {:#06x} at pace {:.2f}, and with R held with {:#06x} at {:.2f}", walk.motion,
                    walk.pace, run.motion, run.pace);
        }
    }
    if (counted && !drink_legs_found.found && drink_legs_tries < LEGS_TRIES) {
        float y[ZaxDrinkLegs::kJoints];
        for (u32 i = 0; i < count; ++i) {
            y[i] = ReadF32(ctx, list + i * JOINT_SIZE + JOINT_WORLD_Y);
        }
        drink_legs_skeleton.Add(y);
        if (drink_legs_skeleton.Ready()) {
            drink_legs_found = drink_legs_skeleton.Find();
            if (drink_legs_found.found) {
                drink_legs_kept[drink_legs_kept_next++ % 4] = {count, shape, drink_legs_found};  // (171)
                std::string from;
                for (int r = 0; r < drink_legs_found.roots; ++r) {
                    const int j = drink_legs_found.root[r];
                    from += fmt::format("{}joint {} (number {}, {:.2f} to {:.2f} high)", r ? ", " : "", j,
                                        rd8(ctx, list + static_cast<u32>(j) * JOINT_SIZE + JOINT_NUMBER),
                                        drink_legs_skeleton.Low(j), drink_legs_skeleton.High(j));
                }
                std::string above;
                for (u32 i = 0; i < count; ++i) {
                    if (drink_legs_found.lower[i] && !drink_legs_found.joints[i]) {
                        above += fmt::format("{}{} (number {})", above.empty() ? "" : ", ", i, rd8(ctx, list + i * JOINT_SIZE + JOINT_NUMBER));
                    }
                }
                LegsLog("the legs are {} of the hunter's {} joints{}: what hangs from {}; with what they hang from, the lower "
                        "body: joint{} {}", drink_legs_found.count, count,
                        drink_legs_found.by_pairs ? " (found as the mirror pair that reaches lowest)" : "", from,
                        drink_legs_found.above == 1 ? "" : "s", above.empty() ? std::string("none") : above);
            } else {
                ++drink_legs_tries;
                LegsLog("the legs were not found among the hunter's {} joints: {}{}", count, drink_legs_found.why,
                        drink_legs_tries < LEGS_TRIES ? "" : " (not looked for again in this hunter: he glides)");
                start_skeleton();  // (looked for again in other frames)
            }
        }
    }
    t.hunter = hunter;
    t.wanted = options.qol_drink_legs && options.qol_drink_walk && f.hunting;
    t.drinking = f.drinking;
    t.moving = stepped;
    t.run = f.run;
    // (the first motion taken in by the model. It may still be blending in: the walk is set at its first frame, where
    // the hunter's update holds it until that blend ends)
    const u16 first_state = static_cast<u16>(rd16(ctx, first + MOTION_STATE));
    t.settled = rd16(ctx, first + MOTION_NUMBER) != 0xffff && (first_state & MOTION_MARKED) == 0;
    t.blending = (first_state & MOTION_BLENDING) != 0;
    // (a drink begun on the run: the game keeps the pose shown as it sets the drink's motion, the stride's, and blends
    // from it. That pose was shown by the update before the one that set the drink: two frames before this one. The
    // walk goes on from there for as long as that blend lasts; later the legs have come to the drink's own stand)
    if (f.drinking && !drink_legs_drank) {
        drink_legs_from_stride = frames - drink_legs_strode_at <= 2;
        drink_legs_stride = {};
        for (const LegsStride& s : drink_legs_strides) {  // (the newest first: the one of two frames ago, or the one before it)
            if (drink_legs_from_stride && s.motion != 0xffff && frames - s.at >= 2 && frames - s.at <= 3) {
                drink_legs_stride = s;
                break;
            }
        }
    }
    drink_legs_drank = f.drinking;
    drink_legs_from_stride = drink_legs_from_stride && f.drinking && t.blending;
    if (drink_legs_from_stride && drink_legs_stride.motion != 0xffff) {
        t.stride = drink_legs_stride.motion;
        t.stride_frame = drink_legs_stride.frame;
        t.stride_pace = drink_legs_stride.pace;
    }
    t.delta = f.delta;
    LegsGame game(ctx, hunter, count);
    const ZaxDrinkLegs::Now now = drink_legs.Advance(t, drink_legs_found, drink_legs_loops, game);
    LegsSay(now, game);
    {  // (0.0.6) the walk to the run or back while drinking: a line each, a few a session
        static int said_switches = 0;
        if (drink_legs.Switches() != said_switches && said_switches < 12) {
            said_switches = drink_legs.Switches();
            LegsLog("the legs went to the {} {:04x} while drinking, at the same point of the stride", f.run ? "run" : "walk",
                    drink_legs.Motion());
        }
    }
    // a drink with steps and without the legs: why, once a drink
    drink_legs_told = drink_legs_told && f.drinking;
    if (t.wanted && f.drinking && stepped && t.settled && now == ZaxDrinkLegs::Now::Nothing && !drink_legs.Busy() &&
        !drink_legs_told) {
        drink_legs_told = true;
        const u16 second = static_cast<u16>(rd16(ctx, game.motion + MOTION_NUMBER));
        if (!drink_legs_found.found) {
            LegsLog("he glides in this drink: his legs are not known ({})",
                    drink_legs_tries >= LEGS_TRIES ? drink_legs_found.why : "he has to walk a moment with his weapon away first");
        } else if (drink_legs_loops.Get(f.run).motion == 0xffff) {
            LegsLog("he glides in this drink: no walk of his has been seen that can be used");
        } else if (second != 0xffff) {
            LegsLog("he glides in this drink: the game plays {:#06x} as his second motion", second);
        } else {
            LegsLog("he glides in this drink: the model did not take a second motion in before");
        }
    }
}

/// The legs let go when the options go off while they walk (QolPadStep, in place of QolDrinkLegs).
void QolDrinkLegsLetGo(RCtx* ctx, u32 hunter) {
    u32 count = 0, list = 0;
    ZaxDrinkLegs::Tick t;
    t.there = LegsMissing(ctx, hunter, &count, &list) == nullptr;
    t.hunter = hunter;
    if (!t.there) {
        drink_legs.Forget();
        return;
    }
    LegsGame game(ctx, hunter, count);
    LegsSay(drink_legs.Advance(t, drink_legs_found, drink_legs_loops, game), game);
}
