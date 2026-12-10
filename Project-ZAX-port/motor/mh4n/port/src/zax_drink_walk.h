#pragma once

#include <cmath>
#include <cstdint>

// Moving while the hunter drinks (hooks.cpp, QolDrinkWalk; option qol_drink_walk).
//
// The game's drink keeps the hunter where he stands. With the option on, the hooks move his place a step a frame
// toward the circle pad while the drink runs. This class is the arithmetic of that step and holds no game memory:
// the hooks give it what they read each frame and write the place it answers.
//
// What it uses, it has seen the game do in this session:
//  - the pace is the one the hunter last walked or ran at (one for the pad alone, one with R held), learned from the
//    places the game itself gave him frame after frame. No pace yet, no step;
//  - the way a heading points is read off the same frames, those where the heading held still: where the hunter went
//    against the heading he had. When they agree closely (or agree mirrored) that is the way steps take, to the
//    nearest quarter turn if it is close to one; while they say nothing clear, a heading is taken as the camera's
//    code has the game's angles (65536 a turn, sin on x and cos on z);
//  - a step the game undoes (the place is back where it was at the next frame) is counted, and after a few in a row
//    no more are asked for in that drink: a wall, or a place that is not what moves the hunter.
// Whenever anything it reads is not a number it expects, it asks for no step: the drink is the game's.
class ZaxDrinkWalk {
public:
    struct Frame {
        bool hunting = false;   // this console's hunter, in a quest
        bool drinking = false;  // the drink runs
        bool walking = false;   // the hunter may be walking by the game's own means (where it learns)
        bool pad = false;       // the circle pad is pushed
        bool run = false;       // R is held
        float x = 0, y = 0, z = 0;  // his place
        std::uint16_t heading = 0;  // where the pad points (valid with `pad`)
        float delta = 0;            // the frame's length, in the game's units (1 at 60 frames a second)
    };
    struct Step {
        bool move = false;
        float x = 0, z = 0;  // the place to write
    };
    // One drink, for the log.
    struct Drink {
        int frames = 0, steps = 0, kept = 0, changed = 0, undone = 0;
        float distance = 0, rise = 0;
        bool gave_up = false;
    };
    enum class Way { Assumed, Seen, Mirrored };  // how a heading's direction is known

    /// The step of this frame, before the hunter's update. As a drink ends, `*has_ended` is set and `*ended` is what
    /// happened in it.
    Step Advance(const Frame& f, Drink* ended = nullptr, bool* has_ended = nullptr) {
        Step out;
        if (has_ended != nullptr) {
            *has_ended = false;
        }
        if (!f.hunting || !Number(f.x) || !Number(f.y) || !Number(f.z) || !(f.delta >= kDeltaMin && f.delta <= kDeltaMax)) {
            Pause();
            return out;
        }
        if (wrote_) {  // what the game made of the last step
            wrote_ = false;
            if (Far(f.x - to_x_, f.z - to_z_) <= kSame) {
                ++drink_.kept;
                undone_run_ = 0;
            } else if (Far(f.x - from_x_, f.z - from_z_) <= kSame) {
                ++drink_.undone;
                if (++undone_run_ >= kUndoneLimit) {
                    drink_.gave_up = true;
                }
            } else {
                ++drink_.changed;  // (a wall, a slope, another unit: the game's answer stands)
                undone_run_ = 0;
            }
        }
        if (seen_ && f.walking && f.pad && !f.drinking) {  // the game's own walking: its pace, and where a heading goes
            const float dx = f.x - last_x_, dz = f.z - last_z_;
            const float pace = Far(dx, dz) / f.delta;
            const int turned = static_cast<std::int16_t>(static_cast<std::uint16_t>(f.heading - last_heading_));
            steady_ = steady_ > 0 && turned >= -kSteadyTurn && turned <= kSteadyTurn ? steady_ + 1 : 1;
            if (pace >= kPaceMin && pace <= kPaceMax) {
                // (0.0.4, Zax: «la animación de beber corriendo está rota»; his log: «pace 14.58, 5.48 with R») R held
                // is not running by itself (weapon out, no stamina, a slope): a frame with R counts as the run only when
                // it is clearly faster than the walk already seen; otherwise it is the walk
                // (0.0.4) the run is told by its speed against the walk (learned, or the hunter's usual walk until
                // then), with R or not: a sprint by the touch controls' lock taught the walk as the run's speed
                const float walk = known_[0] ? pace_[0] : kSeedWalk;
                const int i = pace > walk * kRunAbove ? 1 : 0;
                pace_[i] = known_[i] ? pace_[i] + (pace - pace_[i]) * kLearn : pace;
                known_[i] = true;
                running_ = i == 1;  // (0.0.7 prueba 400: running, not walking, as the drink may start)
                if (steady_ > kSteadyFrames) {  // (he has had time to turn to it: he goes where it points)
                    const int went = Angle(dx, dz);
                    same_.Add(went - f.heading);
                    mirrored_.Add(went + f.heading);
                }
            }
        } else {
            steady_ = 0;
            if (!f.drinking && !f.pad) running_ = false;  // (standing: no run to carry into a drink)
        }
        last_x_ = f.x, last_z_ = f.z;
        last_heading_ = f.heading;
        seen_ = true;

        if (!f.drinking) {
            if (drinking_ && ended != nullptr && has_ended != nullptr) {
                *ended = drink_;
                *has_ended = true;
            }
            drinking_ = false;
            undone_run_ = 0;
            return out;
        }
        if (!drinking_) {
            drinking_ = true;
            drink_runs_ = running_;  // (prueba 400) a drink begun while running; one begun walking or standing stays put
            drink_ = {};
            first_y_ = f.y;
            undone_run_ = 0;
        }
        ++drink_.frames;
        drink_.rise = f.y - first_y_;
        // (0.0.7 prueba 400, Zax: «cuando se avanza y se bebe la animación es rara, como si estuviera patinando… solo que se
        // active cuando se corre; el de caminar se quita») steps only in a drink begun running, while the run is held
        // (R, or the touch controls' run lock, which holds it): walking, the drink is the game's, in place
        if (!f.pad || !f.run || !drink_runs_ || drink_.gave_up) {
            return out;
        }
        // (0.0.4, players: «no funciona, solo hay la acción de consumir») a full install, or a drink before the hunter
        // has walked in this session, has no pace learned yet: the hunter's usual walk and run (seen in Zax's own log:
        // 5.5 and 14.6) until his own are seen
        const int i = 1;  // (prueba 400: only the run's pace)
        const float pace = known_[i] ? pace_[i] : known_[1 - i] && i == 0 ? pace_[1] / (kSeedRun / kSeedWalk)
                                                : known_[1 - i] ? pace_[0] * (kSeedRun / kSeedWalk) : (i ? kSeedRun : kSeedWalk);
        const float step = pace * f.delta;
        const float turn = static_cast<float>(Direction(f.heading)) * (kTwoPi / 65536.0f);
        out.x = f.x + std::sin(turn) * step;
        out.z = f.z + std::cos(turn) * step;
        if (!Number(out.x) || !Number(out.z)) {
            return {};
        }
        out.move = true;
        wrote_ = true;
        from_x_ = f.x, from_z_ = f.z;
        to_x_ = out.x, to_z_ = out.z;
        ++drink_.steps;
        drink_.distance += step;
        return out;
    }

    /// No hunter to follow now (a town, the option off): the next frame starts afresh. What was learned stays.
    void Pause() {
        seen_ = wrote_ = drinking_ = running_ = drink_runs_ = false;
        undone_run_ = steady_ = 0;
    }

    /// A pace is known (else the usual one is taken: a drink with the pad pushed always takes steps).
    bool Ready() const { return known_[0] || known_[1]; }
    /// The pace learned (place units a frame at 60 frames a second), 0 when not yet: the pad alone, or with R.
    float Pace(bool run) const { return known_[run ? 1 : 0] ? pace_[run ? 1 : 0] : 0.0f; }
    /// How the direction of a heading is known now.
    Way HeadingWay() const {
        return same_.Clear() ? Way::Seen : mirrored_.Clear() ? Way::Mirrored : Way::Assumed;
    }
    /// The direction (the game's angle units) a step takes for a heading.
    int Direction(std::uint16_t heading) const {
        switch (HeadingWay()) {
        case Way::Seen: return (heading + Quarter(same_.Mean())) & 0xffff;
        case Way::Mirrored: return (Quarter(mirrored_.Mean()) - heading) & 0xffff;
        default: return heading;
        }
    }
    /// For the log: how closely the frames seen agree (0 to 1) taking headings as they are and mirrored, and the
    /// angle between heading and way in each case (degrees).
    float SameTight() const { return same_.Tight(); }
    float SameDegrees() const { return Degrees(same_.Mean()); }
    float MirroredTight() const { return mirrored_.Tight(); }
    float MirroredDegrees() const { return Degrees(mirrored_.Mean()); }
    float Frames() const { return same_.n; }

    /// The game's angle of a direction (as hooks.cpp's AngleUnits: 0 along +z, a quarter turn along +x).
    static int Angle(float x, float z) {
        return static_cast<int>(std::lround(std::atan2(x, z) * 65536.0f / kTwoPi)) & 0xffff;
    }

private:
    static constexpr float kTwoPi = 6.28318531f;
    static constexpr float kDeltaMin = 0.05f, kDeltaMax = 8.0f;  // a frame from 1/1200 s to 2/15 s
    static constexpr float kPaceMin = 0.5f, kPaceMax = 40.0f;    // place units a frame at 60 frames a second
    static constexpr float kLearn = 0.15f;                       // how much of each new frame the pace takes
    static constexpr float kSame = 0.02f;                        // places this close are the same place
    static constexpr float kFade = 0.99f;                        // the frames seen fade: about the last hundred count
    static constexpr float kFitFrames = 30.0f, kTight = 0.85f;   // enough frames, agreeing this closely, to be clear
    static constexpr int kUndoneLimit = 5;
    static constexpr int kSteadyTurn = 0x0100, kSteadyFrames = 8;  // a heading within 1.4 degrees for this long is steady
    static constexpr int kQuarterNear = 0x05b0;                   // an angle within 8 degrees of a quarter turn is that one

    // Angles seen (the difference between the way gone and the heading), as a mean direction and how tight it is.
    struct Fit {
        float c = 0, s = 0, n = 0;
        void Add(int units) {
            const float a = static_cast<float>(units & 0xffff) * (kTwoPi / 65536.0f);
            c = c * kFade + std::cos(a);
            s = s * kFade + std::sin(a);
            n = n * kFade + 1.0f;
        }
        float Tight() const { return n > 0 ? std::sqrt(c * c + s * s) / n : 0.0f; }
        bool Clear() const { return n >= kFitFrames && Tight() >= kTight; }
        int Mean() const { return Angle(s, c); }
    };

    static bool Number(float v) { return std::isfinite(v) && std::fabs(v) < 1.0e7f; }
    static float Far(float x, float z) { return std::sqrt(x * x + z * z); }
    static float Degrees(int units) { return static_cast<float>(static_cast<std::int16_t>(units)) * (360.0f / 65536.0f); }
    /// `units` as the nearest quarter turn when it is close to one (the game's axes), else as it is.
    static int Quarter(int units) {
        const int nearest = ((units + 0x2000) & 0xc000) & 0xffff;
        const int off = static_cast<std::int16_t>(static_cast<std::uint16_t>(units - nearest));
        return off >= -kQuarterNear && off <= kQuarterNear ? nearest : units & 0xffff;
    }

    bool seen_ = false, wrote_ = false, drinking_ = false;
    bool running_ = false, drink_runs_ = false;  // (prueba 400) running now; the drink began running
    bool known_[2] = {false, false};
    static constexpr float kRunAbove = 1.3f;
    static constexpr float kSeedWalk = 5.5f, kSeedRun = 14.6f;  // (0.0.4) the usual walk and run, until his own are seen  // (0.0.4) how much faster than the walk a frame must be to be the run
    float pace_[2] = {0, 0};
    float last_x_ = 0, last_z_ = 0, from_x_ = 0, from_z_ = 0, to_x_ = 0, to_z_ = 0, first_y_ = 0;
    int undone_run_ = 0, steady_ = 0;
    std::uint16_t last_heading_ = 0;
    Fit same_, mirrored_;
    Drink drink_;
};
