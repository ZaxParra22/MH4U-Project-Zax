#pragma once

#include <algorithm>
#include <bitset>
#include <cmath>
#include <cstdint>

// The legs walk while the hunter drinks and moves (hooks.cpp, QolDrinkLegs; option qol_drink_legs, with qol_drink_walk).
//
// With qol_drink_walk the hunter's place moves while the drink runs, but the drink is one motion of his whole body
// (0x206, set once as the drink starts), so he glides in the drinking pose. The game's models can play more than one
// motion at a time (uModel: eight uModel::Motion, as many in use as its mBlendNum; the hunter's class asks for two).
// A motion after the first is laid over the pose joint by joint: for every joint that motion has a track for, the
// joint's turn and place are taken that motion's way by the track's weight times the motion's own (uModel's motion
// update, 0x0095be00). Which joints those are is written once, when the motion is set, into one record a joint
// (0x34 bytes; +0x30 says which tracks it has), and read from there every frame after. The game uses the hunter's
// second motion that way itself: as he runs and turns, another motion is laid over the run with a weight that follows
// how hard he turns (0x00b3fbdc, 0x00b15b4c: by what they do, his lean into the turn).
//
// So, while he drinks and a step is taken: the motion he last walked (or ran) with is played as the hunter's second
// motion, its records are cleared for every joint that is not of his legs, and its weight is brought up over a few
// frames; the drink goes on in the first motion, untouched, with its own time and effect. When the steps stop while
// he still drinks, the weight is brought down again over as many frames and the second motion is taken away.
//
// How a drink starts and ends is the game's own doing: every action of the hunter sets its motion through one
// function (0x00b07ad0: the first motion set, the second one cleared), and the game then blends every joint from the
// pose it had into the new motion's (0x0095bb00). So as the drink ends the game itself takes the legs' motion away
// and brings the legs from their stride into the next motion. What this put there is told from what the game puts
// there by one attribute the game never asks of a second motion ("no say in where the model goes"): only a second
// motion with it is ever changed or taken away from here.
//
// 0.4.32 (seen on the phone: the legs moved, but it was not the game's run):
//  - the run is the hips' too. What the walk turns is the lower body: the legs and every joint they hang from, up to
//    the top (Legs::lower). The rest of the body hangs from those, so it rides the run's hips as it drinks;
//  - a drink begun on the run goes on with the same stride. While a first motion blends in, the hunter's update
//    holds every motion of his at its frame and, as the blend ends, brings them all to the first one's (0x00b075dc):
//    a walk set then stood still for those frames and started over. Now the walk starts at the frame the stride was
//    shown at, with its whole weight at once, and for the frames the first motion blends in the lower body is held
//    in the pose the game itself kept from the stride (the game blends each joint from the pose it had: that pose,
//    held by the walk instead of fading into the drink). When the blend has ended the walk goes on from that frame;
//  - the same when the game sets the first motion again while he still drinks or eats and moves (a longer meal).
//
// This class is the reasoning of that and holds no game memory: hooks.cpp gives it what it reads each frame and does
// what it asks through `Game`. Nothing it uses is taken as known from the game's files:
//  - which joints are the legs is worked out from the hunter's own skeleton as he walks (Skeleton);
//  - which motion is his walking, and at what pace it plays, is seen as he walks (Loops);
//  - whether the game took the motion, built its records, and still plays it is asked every frame (Advance).
// Whenever something is not as expected it asks for nothing: the hunter glides, as with qol_drink_walk alone.
class ZaxDrinkLegs {
public:
    static constexpr int kJoints = 256;  // (a joint's number in its model is a byte; 0xff is "none")

    // -- Which joints are the legs --

    struct Legs {
        bool found = false;
        std::bitset<kJoints> joints;  // the legs: every joint that hangs from one of `roots`, and those
        int count = 0;                // how many
        std::bitset<kJoints> lower;   // the lower body: the legs and every joint they hang from, up to the top (the hips)
        int above = 0;                // how many of those are not of the legs
        int roots = 0;                // the joints the legs hang from the trunk by (the thighs, or one joint above both)
        int root[6] = {-1, -1, -1, -1, -1, -1};
        bool by_pairs = false;        // found the second way (Skeleton::Find)
        const char* why = "not looked for yet";  // when not found
    };

    /// The hunter's skeleton, seen over some frames of his own walking: how high each joint is, between the lowest
    /// joint (0, the ground under the foot that stands) and the highest (1). The legs are the joints that hang from
    /// the trunk at hip height, reach the ground, and have nothing above the hips hanging from them. When no joints
    /// answer to that (a hunter of other proportions), a second way: of the pairs of joints that are each other's
    /// mirror and hang from the same joint (the thighs are one, the shoulders another), the pair that reaches lowest.
    class Skeleton {
    public:
        /// A hunter with `joints` joints; parent[i] is the joint i hangs from (0xff: none), and mirror[i], if given,
        /// the joint that is its mirror on the other side (itself or 0xff: none).
        void Start(int joints, const std::uint8_t* parent, const std::uint8_t* mirror = nullptr) {
            n_ = joints >= kLeast && joints < kJoints ? joints : 0;
            frames_ = 0;
            for (int i = 0; i < kJoints; ++i) {
                parent_[i] = i < n_ ? parent[i] : 0xff;
                mirror_[i] = i < n_ && mirror != nullptr ? mirror[i] : 0xff;
                lo_[i] = 2.0f, hi_[i] = -1.0f;
            }
        }
        int Joints() const { return n_; }
        int Frames() const { return frames_; }
        /// Enough frames have been seen for Find to answer.
        bool Ready() const { return frames_ >= kFrames; }

        /// One frame: y[i] is how high joint i is in the world. False when the frame says nothing (not numbers, or all
        /// the joints at one height).
        bool Add(const float* y) {
            if (n_ == 0) {
                return false;
            }
            float sorted[kJoints];
            int m = 0;
            for (int i = 0; i < n_; ++i) {
                if (Number(y[i])) {
                    sorted[m++] = y[i];
                }
            }
            if (m < kLeast) {
                return false;
            }
            std::sort(sorted, sorted + m);
            // (a joint the game left where it was made is far from the others: only those near the body count)
            const float low = sorted[(m - 1) / 20], high = sorted[(m - 1) - (m - 1) / 20];
            const float span = high - low;
            if (!(span > kFlat)) {
                return false;
            }
            const float least = low - kBeyond * span, most = high + kBeyond * span;
            float ground = most, top = least;
            for (int i = 0; i < m; ++i) {
                if (sorted[i] >= least && sorted[i] <= most) {
                    ground = std::min(ground, sorted[i]);
                    top = std::max(top, sorted[i]);
                }
            }
            const float height = top - ground;
            if (!(height > kFlat)) {
                return false;
            }
            for (int i = 0; i < n_; ++i) {
                if (Number(y[i]) && y[i] >= least && y[i] <= most) {
                    const float h = (y[i] - ground) / height;
                    lo_[i] = std::min(lo_[i], h);
                    hi_[i] = std::max(hi_[i], h);
                }
            }
            ++frames_;
            return true;
        }

        /// The legs, from the frames seen so far.
        Legs Find() const {
            Legs out;
            if (n_ == 0) {
                out.why = "the hunter has too few or too many joints";
                return out;
            }
            if (frames_ < kFrames) {
                out.why = "he has not walked long enough yet";
                return out;
            }
            // how deep each joint hangs (a joint whose parents go round in a ring hangs from nothing)
            int depth[kJoints];
            for (int i = 0; i < n_; ++i) {
                int d = 0, j = i;
                while (parent_[j] != 0xff && parent_[j] < n_ && d <= n_) {
                    j = parent_[j];
                    ++d;
                }
                if (d > n_) {
                    out.why = "the joints hang from each other in a ring";
                    return out;
                }
                depth[i] = d;
            }
            int order[kJoints];
            for (int i = 0; i < n_; ++i) {
                order[i] = i;
            }
            std::stable_sort(order, order + n_, [&](int a, int b) { return depth[a] > depth[b]; });
            // what hangs from each joint, itself with it: how low and how high it gets, and how many joints
            float sub_lo[kJoints], sub_hi[kJoints];
            int size[kJoints];
            for (int i = 0; i < n_; ++i) {
                sub_lo[i] = lo_[i], sub_hi[i] = hi_[i], size[i] = 1;
            }
            for (int k = 0; k < n_; ++k) {
                const int i = order[k], p = parent_[i];
                if (p != 0xff && p < n_) {
                    sub_lo[p] = std::min(sub_lo[p], sub_lo[i]);
                    sub_hi[p] = std::max(sub_hi[p], sub_hi[i]);
                    size[p] += size[i];
                }
            }
            bool leg[kJoints];
            for (int i = 0; i < n_; ++i) {
                const int p = parent_[i];
                leg[i] = Seen(i) && lo_[i] >= kHipLow && hi_[i] <= kHipHigh  // the joint itself stays at hip height
                         && sub_hi[i] <= kBelow                              // nothing above the hips hangs from it
                         && sub_lo[i] <= kGround                             // it reaches the ground
                         && size[i] >= kChain                                // through a thigh, a shin and a foot at least
                         && p != 0xff && p < n_ && sub_hi[p] >= kTrunk;      // and it hangs from the trunk (the head is there)
            }
            for (int i = 0; i < n_; ++i) {  // (a joint that hangs from another of them is part of that one's legs)
                if (!leg[i]) {
                    continue;
                }
                bool under = false;
                for (int j = parent_[i]; j != 0xff && j < n_; j = parent_[j]) {
                    under = under || leg[j];
                }
                if (under) {
                    continue;
                }
                if (out.roots == static_cast<int>(sizeof(out.root) / sizeof(out.root[0]))) {
                    out.why = "too many joints look like a thigh";
                    return out;
                }
                out.root[out.roots++] = i;
            }
            if (out.roots == 0) {
                // The second way: mirror pairs hanging from one joint; the legs are the pair that reaches lowest.
                int best = -1;
                for (int i = 0; i < n_; ++i) {
                    const int j = mirror_[i], p = parent_[i];
                    if (j <= i || j >= n_ || mirror_[j] != i || p == 0xff || p >= n_ || parent_[j] != p) {
                        continue;
                    }
                    if (size[i] < kChain || size[j] < kChain || !Seen(i) || !Seen(j) ||
                        std::max(sub_lo[i], sub_lo[j]) > kPairGround || std::min(lo_[i], lo_[j]) < kPairHip ||
                        std::max(sub_hi[i], sub_hi[j]) > kPairBelow) {
                        continue;
                    }
                    if (best < 0 || std::max(sub_lo[i], sub_lo[j]) < std::max(sub_lo[best], sub_lo[mirror_[best]])) {
                        best = i;
                    }
                }
                if (best < 0) {
                    out.why = "no joint hangs from the trunk at hip height and reaches the ground";
                    return out;
                }
                out.root[0] = best, out.root[1] = mirror_[best];
                out.roots = 2;
                out.by_pairs = true;
            }
            int feet = 0;
            for (int i = 0; i < n_; ++i) {
                bool in = false;
                for (int j = i; j != 0xff && j < n_ && !in; j = parent_[j]) {
                    for (int r = 0; r < out.roots; ++r) {
                        in = in || out.root[r] == j;
                    }
                }
                if (in) {
                    out.joints.set(static_cast<std::size_t>(i));
                    ++out.count;
                    // (a foot: a joint that comes down to the ground, hanging from one that does not, the shin)
                    const int p = parent_[i];
                    const float ground = out.by_pairs ? kPairGround : kGround;
                    feet += Seen(i) && lo_[i] <= ground && p != 0xff && p < n_ && !(Seen(p) && lo_[p] <= ground) ? 1 : 0;
                }
            }
            if (out.count < 2 * kChain - 2 || out.count * 10 > n_ * 7 || feet < 2) {
                out.joints.reset();
                out.count = 0;
                out.why = feet < 2 ? "fewer than two feet come down to the ground" : "they are too few or too many joints for two legs";
                return out;
            }
            out.lower = out.joints;
            for (int r = 0; r < out.roots; ++r) {  // (what the legs hang from: the hips, and what carries them)
                int steps = 0;
                for (int j = parent_[out.root[r]]; j != 0xff && j < n_ && steps <= n_; j = parent_[j], ++steps) {
                    if (!out.lower[static_cast<std::size_t>(j)]) {
                        out.lower.set(static_cast<std::size_t>(j));
                        ++out.above;
                    }
                }
            }
            out.found = true;
            out.why = "";
            return out;
        }

        /// For the log: how low and how high joint i was seen (0 the ground, 1 the top of the hunter).
        float Low(int i) const { return i >= 0 && i < n_ && Seen(i) ? lo_[i] : -1.0f; }
        float High(int i) const { return i >= 0 && i < n_ && Seen(i) ? hi_[i] : -1.0f; }

    private:
        static constexpr int kLeast = 12;     // fewer joints than this is not a hunter
        static constexpr int kFrames = 30;    // frames of walking before the legs are looked for (a stride or two)
        static constexpr float kFlat = 1.0e-3f;
        static constexpr float kBeyond = 0.6f;  // a joint this much of the body's span outside it is not of the body now
        static constexpr float kHipLow = 0.25f, kHipHigh = 0.70f;  // where a thigh's own joint stays
        static constexpr float kBelow = 0.74f;   // the highest anything hanging from a thigh gets (a shoulder is above it)
        static constexpr float kGround = 0.12f;  // a foot comes this low in each stride
        static constexpr float kTrunk = 0.85f;   // what the thighs hang from carries the head
        static constexpr int kChain = 3;
        // (the second way is looser: the pair only has to start above the knees, stay below the head, and reach low)
        static constexpr float kPairHip = 0.2f, kPairBelow = 0.9f, kPairGround = 0.2f;

        static bool Number(float v) { return std::isfinite(v) && std::fabs(v) < 1.0e7f; }
        bool Seen(int i) const { return hi_[i] >= lo_[i]; }

        int n_ = 0, frames_ = 0;
        std::uint8_t parent_[kJoints] = {}, mirror_[kJoints] = {};
        float lo_[kJoints] = {}, hi_[kJoints] = {};
    };

    // -- Which motion the legs take --

    struct Loop {
        std::uint16_t motion = 0xffff;  // the game's number of it (0xffff: none)
        float pace = 1.0f;              // the pace the game played it at
    };

    /// The motions the hunter walks and runs with, seen in the game's own walking: the one his first motion stays on
    /// while he moves with the pad pushed (one for the pad alone, one with R held). One that goes round by itself is
    /// taken first; one that ends (the game would be setting it again at each stride) only when no other has been seen
    /// and it has stayed for much longer.
    class Loops {
    public:
        void Forget() { *this = Loops(); }

        /// One frame of the game's own walking: the first motion's number, its attributes (bit 2: it ends, it does not
        /// go round by itself), the pace it plays at, its last frame, and the frame's length (1 at 60 frames a second).
        /// True when the frame counted: the motion has stayed long enough to be the walk itself.
        bool Watch(bool run, std::uint16_t motion, std::uint32_t attributes, float pace, float last, float delta) {
            if (motion == 0xffff || !(delta > 0.0f) || !(delta < 16.0f)) {
                Rest();
                return false;
            }
            held_ = motion == watched_ && run == watched_run_ ? held_ + delta : delta;
            watched_ = motion, watched_run_ = run;
            if (held_ < kHeld || !(last >= kShortest) || !(pace >= kPaceMin && pace <= kPaceMax)) {
                return false;
            }
            const bool ends = (attributes & 4) != 0;
            Seen* list = seen_[run ? 1 : 0];
            Seen* slot = nullptr;
            for (int i = 0; i < kSeen; ++i) {
                if (list[i].motion == motion) {
                    slot = &list[i];
                }
            }
            if (slot == nullptr) {  // (in place of the one seen least)
                slot = &list[0];
                for (int i = 1; i < kSeen; ++i) {
                    if (list[i].frames < slot->frames) {
                        slot = &list[i];
                    }
                }
                *slot = {motion, 0.0f, pace, ends};
            }
            slot->ends = ends;
            for (int i = 0; i < kSeen; ++i) {  // (what he walked with before fades as he walks with another)
                if (&list[i] != slot) {
                    list[i].frames = std::max(0.0f, list[i].frames - delta * kFade);
                }
            }
            slot->frames = std::min(kMost, slot->frames + delta);
            slot->pace += (pace - slot->pace) * kLearn;
            return true;
        }
        /// (171, seen in Zax's log: «he glides in this drink: no walk of his has been seen that can be used» in the first
        /// drinks of every hunt) A walk to begin with, before the hunter's own has been seen for long enough: taken as
        /// one seen just long enough, so the first drink already walks. What the game is then seen to play takes its
        /// place by itself (it gathers more frames), and one the game will not play is refused as any other.
        void Seed(bool run, std::uint16_t motion, float pace) {
            Seen* list = seen_[run ? 1 : 0];
            for (int i = 0; i < kSeen; ++i) {
                if (list[i].motion == motion) {
                    return;
                }
            }
            for (int i = 0; i < kSeen; ++i) {
                if (list[i].motion == 0xffff) {
                    list[i] = {motion, kEnough, pace, false};
                    return;
                }
            }
        }
        /// A frame he is not walking in.
        void Rest() {
            watched_ = 0xffff;
            held_ = 0.0f;
        }

        /// The motion to walk with (`run`: with R held); the other one when that one has not been seen; none (0xffff)
        /// when neither has.
        Loop Get(bool run) const {
            for (int pass = 0; pass < 4; ++pass) {  // (going round: this one, the other one; then those that end)
                const Seen* list = seen_[(run ? 1 : 0) ^ (pass & 1)];
                const bool ends = pass >= 2;
                const Seen* best = nullptr;
                for (int i = 0; i < kSeen; ++i) {
                    if (list[i].motion != 0xffff && list[i].ends == ends && list[i].frames >= (ends ? kEnoughEnding : kEnough) &&
                        !Refused(list[i].motion) && (best == nullptr || list[i].frames > best->frames)) {
                        best = &list[i];
                    }
                }
                if (best != nullptr) {
                    return {best->motion, best->pace};
                }
            }
            return {};
        }
        bool Known() const { return Get(false).motion != 0xffff; }
        /// `motion` is one of the walks seen for long enough, and not refused: the stride can go on with it.
        bool Usable(std::uint16_t motion) const {
            if (motion == 0xffff || Refused(motion)) {
                return false;
            }
            for (int r = 0; r < 2; ++r) {
                for (int i = 0; i < kSeen; ++i) {
                    if (seen_[r][i].motion == motion && seen_[r][i].frames >= (seen_[r][i].ends ? kEnoughEnding : kEnough)) {
                        return true;
                    }
                }
            }
            return false;
        }

        /// (0.0.6) `motion` is one he was seen running with (with R held), not one he walked with.
        bool Ran(std::uint16_t motion) const {
            for (int i = 0; i < kSeen; ++i) {
                if (seen_[1][i].motion == motion) return true;
            }
            return false;
        }

        /// The game would not play this one as a second motion, or it does not turn the legs: not asked for again.
        void Refuse(std::uint16_t motion) {
            if (!Refused(motion)) {
                refused_[refusals_++ % kSeen] = motion;
            }
        }

    private:
        static constexpr int kSeen = 4;
        static constexpr float kHeld = 20.0f;     // frames a motion has to stay before it counts as the walk itself
        static constexpr float kEnough = 30.0f;   // frames seen before it is used
        static constexpr float kEnoughEnding = 150.0f;  // and before one that ends is
        static constexpr float kMost = 600.0f, kFade = 0.5f, kLearn = 0.2f;
        static constexpr float kShortest = 4.0f;  // a walk has more frames than this
        static constexpr float kPaceMin = 0.05f, kPaceMax = 8.0f;

        struct Seen {
            std::uint16_t motion = 0xffff;
            float frames = 0.0f, pace = 1.0f;
            bool ends = false;
        };
        bool Refused(std::uint16_t motion) const {
            for (int i = 0; i < kSeen; ++i) {
                if (refused_[i] == motion) {
                    return true;
                }
            }
            return false;
        }

        Seen seen_[2][kSeen];
        std::uint16_t refused_[kSeen] = {0xffff, 0xffff, 0xffff, 0xffff};
        int refusals_ = 0;
        std::uint16_t watched_ = 0xffff;
        bool watched_run_ = false;
        float held_ = 0.0f;
    };

    // -- The second motion, frame by frame --

    /// The hunter's second motion, as hooks.cpp reaches it in the game's memory.
    struct Game {
        virtual ~Game() = default;
        /// The motion it plays now (0xffff: none).
        virtual std::uint16_t Playing() = 0;
        /// What plays there was put there by Start (it carries the attribute the game never gives a second motion).
        virtual bool Mine() = 0;
        /// The model has taken in what was set there (its records are built for it).
        virtual bool SetUp() = 0;
        /// Plays `motion` there from the frame `first`, going round at `pace`, blended in from what is shown over `blend`
        /// frames (0: at once), with no weight yet and no say in where the hunter goes, and has the model take it in
        /// at once. False when the game did not take it.
        virtual bool Start(std::uint16_t motion, float pace, float first, float blend) = 0;
        /// Plays nothing there.
        virtual void Stop() = 0;
        /// Clears the records of every joint outside `lower`, so that the motion turns only those, and has it go
        /// round if it is one that ends. Returns how many of `legs` it has a track to turn with (negative: the
        /// records are not there).
        virtual int KeepOnly(const std::bitset<kJoints>& lower, const std::bitset<kJoints>& legs) = 0;
        /// Its weight over the first motion's pose, 0 to 1.
        virtual void Weight(float weight) = 0;
        /// The frame it is at (the one the next update shows), and that frame set.
        virtual float Frame() = 0;
        virtual void Frame(float frame) = 0;
        /// Its last frame (it goes round from there to its first).
        virtual float Last() = 0;
        /// The joints of `lower` are held, whole, in the pose the game kept of them as it set the first motion (a joint
        /// the game kept none of: the pose it was last shown in), for as long as this is asked each frame: the pose
        /// is shown in place of the walk's.
        virtual void Hold(const std::bitset<kJoints>& lower) = 0;
        /// They are shown the walk's way again; and no pose kept of them (by the game or by Hold) is blended in.
        virtual void Release(const std::bitset<kJoints>& lower) = 0;
    };

    struct Tick {
        bool there = false;         // this console's hunter can be reached, and has a second motion to use
        std::uint32_t hunter = 0;   // which hunter (another one starts afresh)
        bool wanted = false;        // the option is on, in a quest
        bool drinking = false;      // the drink (or the meal) runs
        bool moving = false;        // and this frame took a step (zax_drink_walk.h)
        bool run = false;           // with R held
        bool settled = false;       // the model has taken the hunter's first motion in (it may still be blending in)
        bool blending = false;      // and that motion is still blending in (the hunter's update holds every motion)
        // He was walking by himself as this drink began (two frames ago at most): the motion he walked with, the
        // frame of it the last picture of that walk showed, and its pace. 0xffff: he stood.
        std::uint16_t stride = 0xffff;
        float stride_frame = 0.0f, stride_pace = 1.0f;
        float delta = 1.0f;         // the frame's length (1 at 60 frames a second)
    };
    enum class Now {
        Nothing,
        Started,    // the walk was set as the second motion, its records cut down to the lower body: from here on it walks
        Ended,      // the legs were let go from here (the steps ended, or the option went off)
        Taken,      // the game set the second motion itself (it does at each new action: so the drink ends)
        Retaken,    // the game set it itself and the drink goes on: the walk was set again, at the stride it was shown at
        NotTaken,   // the game did not take the motion
        NotBuilt,   // the model never took the motion in
        NoLegs,     // the motion has no tracks for the legs
    };

    /// One frame, before the hunter's update. Returns what changed in it.
    Now Advance(const Tick& t, const Legs& legs, Loops& loops, Game& game) {
        if (!t.there) {  // (nothing to reach it through this frame: what is known of it is kept for the next)
            return Now::Nothing;
        }
        if (t.hunter != hunter_) {  // (another hunter: the motion went with the one it was set in)
            state_ = State::Idle;
            hunter_ = t.hunter;
            left_ = false;
            weight_ = 0.0f;
            holding_ = false;
        }
        const float delta = t.delta > 0.0f && t.delta < 16.0f ? t.delta : 1.0f;
        const bool want = t.wanted && t.drinking && t.moving && legs.found;
        cooling_ = std::max(0.0f, cooling_ - delta);
        if (state_ == State::Idle) {
            if (left_) {  // (lost sight of while it was set: if it is still there, and still this one's, taken away)
                left_ = false;
                if (game.Playing() == motion_ && game.Mine()) {
                    game.Release(legs.lower);
                    game.Weight(0.0f);
                    game.Stop();
                    return Now::Ended;
                }
            }
            if (!want || !t.settled || cooling_ > 0.0f) {
                return Now::Nothing;
            }
            // (a drink begun on the run goes on with the walk he ran with, at the stride that was shown)
            const bool stride = t.stride != 0xffff && loops.Usable(t.stride);
            const Loop loop = stride ? Loop{t.stride, t.stride_pace} : loops.Get(t.run);
            return Begin(t, legs, loops, game, loop, stride, t.stride_frame, delta);
        }
        // (set again by the game, with this motion or another, or cleared: its own now, with its records whole)
        if (game.Playing() != motion_ || !game.Mine() || !game.SetUp()) {
            const Loop again{motion_, pace_};
            const float frame = shown_before_;  // (the last picture with the walk in it was made two updates ago)
            state_ = State::Idle;
            weight_ = 0.0f;
            holding_ = false;
            // The drink goes on and so do the steps (the game set its first motion again: a longer meal): the walk
            // again, at once, from the stride the game has just kept the lower body's pose of.
            if (want && t.settled && was_whole_ && game.Playing() == 0xffff && loops.Usable(again.motion)) {
                const Now now = Begin(t, legs, loops, game, again, true, frame, delta);
                return now == Now::Started ? Now::Retaken : now;
            }
            return Now::Taken;
        }
        if (holding_) {
            if (t.blending) {
                game.Hold(legs.lower);  // (and the walk stays at the frame of that pose: it goes on from there)
                game.Frame(frame_);
            } else {
                // (the blend has ended: the walk goes on, a step past the stride that was held; at its very end the
                // game takes it round itself)
                const float next = frame_ + pace_ * delta;
                frame_ = next < game.Last() ? next : frame_;
                game.Release(legs.lower);
                game.Frame(frame_);
                holding_ = false;
            }
        }
        // (0.0.6, Zax: «pon animación de caminar cuando bebes, recicla la de correr y se ve raro; cuando corre corre y
        // cuando camina camina, sin pausas, todo al mismo tiempo y coordinado») R pressed or let go while he drinks and
        // moves: the legs go to the run or to the walk at once, at the same point of the stride (the step's half that
        // was shown goes on in the other motion), whole, without a pause; a drink begun on the run walks when he walks.
        if (!holding_ && want && weight_ > 0.0f && t.run != run_) {
            const Loop other = loops.Get(t.run);
            if (other.motion != 0xffff && other.motion != motion_ && loops.Ran(other.motion) == t.run) {
                const Now now = Switch(legs, loops, game, other);
                if (now != Now::Started) return now;
            } else {
                run_ = t.run;  // (no other one known: this one goes on, and is not asked for again each frame)
            }
        }
        if (!holding_) {
            Carry(want, delta, game);
        }
        Note(game);
        if (weight_ <= 0.0f && !want) {
            rested_ += delta;
            if (!t.wanted || !t.drinking || rested_ > kRest) {
                game.Stop();
                state_ = State::Idle;
                return Now::Ended;
            }
        } else {
            rested_ = 0.0f;
        }
        was_whole_ = weight_ >= 1.0f;
        return Now::Nothing;
    }

    /// The second motion is in use for the legs (it has to be let go even when the option goes off).
    bool Busy() const { return state_ != State::Idle; }
    /// The second motion cannot be reached this frame (the hunter is not there, or not as expected): nothing is held
    /// any more. If a motion of this was set, it is looked for when the hunter can be reached again.
    void Forget() {
        left_ = left_ || state_ != State::Idle;
        state_ = State::Idle;
        weight_ = 0.0f;
        holding_ = false;
    }
    /// For the log: the motion the legs walk with, their weight now, for how many frames they have walked, whether the
    /// lower body is held in the stride's pose now, and the frame the walk was last set at.
    std::uint16_t Motion() const { return motion_; }
    float Weight() const { return weight_; }
    float Frames() const { return frames_; }
    bool Holding() const { return holding_; }
    float StartedAt() const { return frame_; }

private:
    enum class State { Idle, Walking };
    static constexpr float kRamp = 6.0f;    // frames the legs take to come in and to go out (the drink's own blend: 4 + 2)
    static constexpr float kCool = 600.0f;  // frames before another try when the model did not take the motion in
    static constexpr float kRest = 90.0f;   // frames the walk is kept ready, without weight, between steps of one drink
    static constexpr int kTracks = 4;       // a walk turns two thighs and two shins at least

    /// Sets `loop` as the second motion. `stride`: it goes on from a stride that was being shown (the frame `frame` of
    /// it): whole at once, and held in the pose kept of that stride while the first motion blends in. Otherwise from
    /// its first frame, its weight coming up over a few frames.
    Now Begin(const Tick& t, const Legs& legs, Loops& loops, Game& game, const Loop& loop, bool stride, float frame,
              float delta) {
        if (loop.motion == 0xffff || game.Playing() != 0xffff) {  // (nothing to walk with, or the game uses it)
            return Now::Nothing;
        }
        if (!game.Start(loop.motion, loop.pace, stride ? frame : 0.0f, 0.0f)) {
            loops.Refuse(loop.motion);
            return Now::NotTaken;
        }
        game.Weight(0.0f);
        motion_ = loop.motion, pace_ = loop.pace;
        run_ = loops.Ran(loop.motion);
        weight_ = 0.0f;
        frames_ = 0.0f;
        rested_ = 0.0f;
        holding_ = false;
        was_whole_ = false;
        if (!game.SetUp()) {  // (the model did not take it in: its records are not there to cut down)
            game.Stop();
            cooling_ = kCool;
            return Now::NotBuilt;
        }
        if (game.KeepOnly(legs.lower, legs.joints) < kTracks) {
            game.Stop();
            loops.Refuse(motion_);
            return Now::NoLegs;
        }
        state_ = State::Walking;
        if (stride) {
            // (Start may have brought the frame into the motion's length: the game's own answer is the one kept)
            frame_ = game.Frame();
            weight_ = 1.0f;
            game.Weight(1.0f);
            frames_ += delta;
            if (t.blending) {
                game.Hold(legs.lower);
                holding_ = true;
            } else {
                game.Release(legs.lower);
            }
            was_whole_ = true;
        } else {
            frame_ = 0.0f;
            Carry(true, delta, game);
        }
        shown_before_ = shown_ = frame_;
        return Now::Started;
    }

    /// (0.0.6) The walk changed for the run or the run for the walk while he drinks and moves: the other motion set
    /// in its place at the same point of its stride, with the weight the legs had, cut down to the lower body again.
    /// What the game does not take: the legs let go (he glides until the next step chooses again).
    Now Switch(const Legs& legs, Loops& loops, Game& game, const Loop& loop) {
        const float last = game.Last();
        const float phase = last > 0.0f ? std::clamp(game.Frame() / last, 0.0f, 0.999f) : 0.0f;
        const float weight = weight_;
        game.Release(legs.lower);
        game.Stop();
        if (!game.Start(loop.motion, loop.pace, 0.0f, 0.0f) || !game.SetUp()) {
            game.Stop();
            loops.Refuse(loop.motion);
            state_ = State::Idle;
            weight_ = 0.0f;
            return Now::Ended;
        }
        if (game.KeepOnly(legs.lower, legs.joints) < kTracks) {
            game.Stop();
            loops.Refuse(loop.motion);
            state_ = State::Idle;
            weight_ = 0.0f;
            return Now::Ended;
        }
        const float its_last = game.Last();
        frame_ = its_last > 0.0f ? phase * its_last : 0.0f;
        game.Frame(frame_);
        motion_ = loop.motion, pace_ = loop.pace;
        run_ = loops.Ran(loop.motion);
        weight_ = weight;
        game.Weight(weight_);
        shown_before_ = shown_ = frame_;
        ++switches_;
        return Now::Started;
    }
    /// For the log: how many times the legs went from the walk to the run or back.
    public: int Switches() const { return switches_; }
    private:

    /// This frame's weight: up a step (`in`) or down one.
    void Carry(bool in, float delta, Game& game) {
        const float step = delta / kRamp;
        weight_ = in ? std::min(1.0f, weight_ + step) : std::max(0.0f, weight_ - step);
        game.Weight(weight_);
        frames_ += weight_ > 0.0f ? delta : 0.0f;
    }

    /// The frame the walk is shown at in this update, kept with the one before it: when the game takes the second
    /// motion away, the last picture with the walk in it is the one made two updates before that is seen here.
    void Note(Game& game) {
        shown_before_ = shown_;
        shown_ = holding_ ? frame_ : game.Frame();
    }

    State state_ = State::Idle;
    std::uint32_t hunter_ = 0;
    std::uint16_t motion_ = 0xffff;  // the walk last set
    float pace_ = 1.0f;              // and its pace
    bool left_ = false;              // it may still be set, in a hunter this lost sight of
    bool holding_ = false;           // the lower body is held in the stride's pose (the first motion blends in)
    bool was_whole_ = false;         // it had its whole weight at the last frame
    float weight_ = 0.0f, rested_ = 0.0f, frames_ = 0.0f, cooling_ = 0.0f;
    float frame_ = 0.0f;             // the frame of the stride held, where the walk goes on from
    float shown_ = 0.0f, shown_before_ = 0.0f;  // the walk's frame at the last update and at the one before
    bool run_ = false;               // (0.0.6) the motion set is a run (seen with R held), not a walk
    int switches_ = 0;               // (0.0.6) walk to run or back, while drinking
};
