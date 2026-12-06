// Included in NativeGpu::Impl. A frame uses the world depth once, before its overlays: the depth of field (a triangle
// over the picture, from a copy of it), the glow (the picture's bright parts spread on a small image and laid over it by
// a blend: RecordGlow), and the 3D relief's subject (one texel, read back: the relief itself moves the game's own
// geometry in its vertex stage, ZaxEye in gpu/shader/zax_eye.h, from FillEye's values).
    static constexpr u32 kFocusDone = ~0u;
    u32 focus_top_address_ = 0, focus_color_ = 0;
    u64 focus_depth_ = 0, focus_last_world_draw_ = 0;
    bool focus_reversed_ = false;   // which way the depth runs (nearer is higher), settled over frames: FocusVote
    bool focus_top_flip_ = false;   // the last top-screen transfer flipped its rows (which way the tilt runs in the target)
    // A frame's world draws vote for which way their depth test runs; one odd frame (a draw of the sky, an effect with the
    // other test) can no longer turn the planes inside out for a frame, which flickered: a new way has to win 8 frames in
    // a row. (log.txt) How often the pass ran, a line every ten seconds for the first minute: FocusReport.
    u32 focus_votes_high_ = 0, focus_votes_low_ = 0, focus_vote_streak_ = 0;
    bool focus_settled_ = false;
    u32 focus_frames_ = 0, focus_runs_ = 0, focus_runs_late_ = 0, focus_missed_ = 0, focus_reports_ = 0;
    const char* focus_miss_ = "";

    // ---- The 3D relief's eye. Its subject: the average depth of 25 points over the middle of the world's picture (not
    // the sky), drawn into one texel of a tiny image and read back a few frames later (FocusProbe), smoothed. The
    // phone's tilt is taken once a frame, at the top screen's transfer, so every draw of a frame moves alike.
    struct FocusProbe {
        std::shared_ptr<rhi::Buffer> readback;
        rhi::TimelineValue ready = 0;  // the submission that fills it
        bool waiting = false;          // recorded, not read yet
        bool unsubmitted = false;      // in the recording not submitted yet (FlushRecording sets `ready`)
    };
    std::array<FocusProbe, 3> focus_probes_{};
    std::shared_ptr<rhi::Image> focus_probe_image_;
    std::shared_ptr<rhi::Pipeline> focus_probe_pipeline_;
    std::vector<u32> focus_probe_fs_;
    bool focus_probe_failed_ = false;
    float eye_focus_ = 0.0f;              // the subject's near depth (nearer is higher), smoothed; 0: none yet
    u32 eye_target_ = 0;                  // the colour target the world was last drawn into
    float eye_tilt_x_ = 0.0f, eye_tilt_y_ = 0.0f;  // (the frame's)
    u32 eye_draws_ = 0;                   // (FocusReport) draws moved
    u32 focus_level_skips_ = 0;           // (135) relief-only frames with the phone level: the probe 1 in 30

    rhi::Pipeline* FocusProbePipeline() {
        if (focus_probe_pipeline_ || focus_probe_failed_) return focus_probe_pipeline_.get();
        std::string error;
        if ((focus_vs_.empty() && !shader::CompileGlslToSpirv(kScreenVertexGlsl,focus_vs_,error)) ||
            !fragment::CompileFragmentGlslToSpirv(kZaxFocusProbeFragment,focus_probe_fs_,error)) {
            MH4N_LOG(Error,kLog,"relief probe shaders: {}",error);
            focus_probe_failed_ = true;
            return nullptr;
        }
        rhi::GraphicsPipelineDesc d;
        d.vertex.spirv=focus_vs_;
        d.fragment.spirv=focus_probe_fs_;
        d.topology=rhi::Topology::TriangleList;
        d.color_format=rhi::Format::Rgba8Unorm;
        d.sets={SceneSetDesc()};
        d.name="MH4U relief probe";
        auto pipeline=backend_->CreateGraphicsPipeline(d);
        if (!pipeline.ok()) {
            MH4N_LOG(Error,kLog,"relief probe pipeline: {}",pipeline.error());
            focus_probe_failed_ = true;
            return nullptr;
        }
        if (!focus_arena_) focus_arena_=std::make_unique<rhi::BindingArena>(backend_);
        focus_probe_pipeline_=*pipeline;
        return focus_probe_pipeline_.get();
    }

    // One texel: the subject's depth over `area` of the world's depth (in the recording, before the overlays).
    void RecordFocusProbe(Target& depth, const rhi::Rect& area) {
        FocusProbe* slot=nullptr;
        for (FocusProbe& p : focus_probes_) if (!p.waiting) { slot=&p; break; }
        if (!slot) return;  // (all three still on their way back: this frame goes without)
        rhi::Pipeline* pipeline=FocusProbePipeline();
        if (!pipeline) return;
        if (!focus_probe_image_) {
            rhi::ImageDesc d;
            d.width=1;
            d.height=1;
            d.format=rhi::Format::Rgba8Unorm;
            d.name="relief probe";
            auto image=backend_->CreateImage(d);
            if (!image.ok()) return;
            focus_probe_image_=*image;
        }
        if (!slot->readback) {
            rhi::BufferDesc b;
            b.size=256;
            b.heap=rhi::Heap::Readback;
            b.usage=rhi::BufferUsage::Transfer;
            b.name="relief probe readback";
            auto buffer=backend_->CreateBuffer(b);
            if (!buffer.ok()) return;
            slot->readback=*buffer;
        }
        struct alignas(16) Uniform {
            s32 rect[4];
            float effect[4];
            float extra[4];
        } params={{area.x,area.y,area.x+static_cast<s32>(area.width)-1,area.y+static_cast<s32>(area.height)-1},
                  {0.f,0.f,focus_reversed_?1.f:0.f,1.f},{0.f,0.f,0.f,0.f}};
        const auto alignment=std::max<u64>(backend_->Caps().uniform_buffer_offset_alignment,256);
        auto alloc=vs_ring_->Map(sizeof(params),alignment);
        if (!alloc.ok()) return;
        std::memcpy(alloc->data.data(),&params,sizeof(params));
        vs_ring_->GetBuffer()->Flush(alloc->offset,sizeof(params));
        if (!vs_ring_->Commit(sizeof(params)).ok()) return;
        auto set=focus_arena_->Acquire(SceneSetDesc());
        if (!set.ok()) return;
        if (!(**set).SetSampledImage(0,*depth.image,rhi::ImageView::Depth).ok() ||
            !(**set).SetSampledImage(1,*depth.image,rhi::ImageView::Depth).ok() ||
            !(**set).SetUniformBuffer(2,*vs_ring_->GetBuffer(),alloc->offset,sizeof(params)).ok()) return;
        rhi::TargetPassDesc pass;
        pass.color=focus_probe_image_.get();
        pass.color_load=rhi::LoadOp::DontCare;
        pass.area=rhi::Rect{0,0,1,1};
        rec_->BeginTargetPass(pass);
        rec_->SetPipeline(*pipeline);
        rec_->Bind(**set,0);
        rec_->SetViewport(rhi::Viewport{0,0,1.0f,1.0f,0,1});
        rec_->SetScissor(rhi::Rect{0,0,1,1});
        rec_->Draw(3);
        rec_->EndPass();
        rhi::BufferImageRegion region;
        region.image_rect=rhi::Rect{0,0,1,1};
        region.aspect=rhi::ImageAspect::Color;
        rec_->CopyImageToBuffer(*focus_probe_image_,*slot->readback,std::span<const rhi::BufferImageRegion>(&region,1));
        slot->waiting=true;
        slot->unsubmitted=true;
        slot->ready=0;
        dynamic_applied_=false;
    }

    // After a submission: the probes recorded in it are filled by it.
    void FocusProbesSubmitted(rhi::TimelineValue value) {
        for (FocusProbe& p : focus_probes_) {
            if (!p.unsubmitted) continue;
            p.unsubmitted=false;
            p.ready=value;
            if (value==0) p.waiting=false;  // (nothing was submitted: it will never fill)
        }
    }

    // At each top screen's transfer: the probes the GPU has finished, oldest first, into the smoothed subject; then the
    // frame's tilt.
    void CollectFocusProbes() {
        const rhi::TimelineValue done=backend_->CompletedValue();
        for (;;) {
            FocusProbe* oldest=nullptr;
            for (FocusProbe& p : focus_probes_) {
                if (p.waiting && !p.unsubmitted && p.ready!=0 && p.ready<=done && (!oldest || p.ready<oldest->ready)) oldest=&p;
            }
            if (!oldest) break;
            oldest->readback->Invalidate(0,4);
            const u8* b=oldest->readback->Mapped().data();
            const float f=static_cast<float>((u32{b[0]}<<16)|(u32{b[1]}<<8)|u32{b[2]})/16777215.0f;
            oldest->waiting=false;
            // (about a quarter of a second to settle: a passing arm or a turning monster does not pull the planes)
            if (f>0.0f) eye_focus_ = eye_focus_>0.0f ? eye_focus_+(f-eye_focus_)*0.15f : f;
        }
        eye_tilt_x_=mh4n::tilt_x.load(std::memory_order_relaxed);
        eye_tilt_y_=mh4n::tilt_y.load(std::memory_order_relaxed);
    }

    // A 3D world draw's vertex uniforms: its eye's shift (ZaxEye). Nothing while the subject is unknown or the phone
    // is held level.
    void FillEye(const pica::PicaState& state, shader::VertexUniformData& data, int relief) {
        if (eye_focus_<=0.0f || (std::abs(eye_tilt_x_)<0.001f && std::abs(eye_tilt_y_)<0.001f)) return;
        const auto& regs=state.regs;
        const float vw=pica::Float24ToFloat(pica::BitsOf(regs[kRegViewportSizeX],0,24))*2.0f;
        const float vh=pica::Float24ToFloat(pica::BitsOf(regs[kRegViewportSizeY],0,24))*2.0f;
        if (!(vw>1.0f && vh>1.0f)) return;
        // The farthest plane's shift, towards the eyes (behind the subject things follow them, as through a window): up
        // to 12 pixels of the console's screen with the relief at full. The top screen's picture is drawn turned
        // (kScreenFragmentGlsl): screen x runs along the picture's rows, up it unless the transfer flips them, and
        // screen y along its columns, backwards.
        const float k=12.0f*std::sqrt(static_cast<float>(relief)*0.01f);
        const float sx=eye_tilt_x_*k, sy=eye_tilt_y_*k;
        const bool turned=vh>vw;
        const float dx=turned ? -sy : sx;
        const float dy=turned ? (focus_top_flip_ ? sx : -sx) : sy;
        data.zax_eye[0]=2.0f*dx/vw;
        data.zax_eye[1]=2.0f*dy/vh;
        data.zax_eye[2]=eye_focus_;
        data.zax_eye[3]=focus_reversed_ ? 1.0f : 0.0f;
        data.zax_depth[0]=pica::Float24ToFloat(pica::BitsOf(regs[fragment::freg::kViewportDepthRange],0,24));
        data.zax_depth[1]=pica::Float24ToFloat(pica::BitsOf(regs[fragment::freg::kViewportDepthNearPlane],0,24));
        data.zax_depth[2]=pica::BitsOf(regs[fragment::freg::kDepthmapEnable],0,1)==
                          static_cast<u32>(fragment::regenum::DepthBuffering::WBuffering) ? 1.0f : 0.0f;
        ++eye_draws_;
    }

    void FocusVote() {
        if (!focus_votes_high_ && !focus_votes_low_) return;
        const bool high = focus_votes_high_ >= focus_votes_low_;
        if (high == focus_reversed_) { focus_vote_streak_ = 0; return; }
        if (!focus_settled_ || ++focus_vote_streak_ >= 8) {
            focus_reversed_ = high;
            focus_vote_streak_ = 0;
        }
        focus_settled_ = true;
    }

    // At each top screen's transfer, after the pass had its chance.
    void FocusReport() {
        focus_votes_high_ = focus_votes_low_ = 0;
        if (++focus_frames_ < 600) return;
        if (focus_reports_ < 6 && (mh4n::scene_focus.load(std::memory_order_relaxed) > 0 ||
                                   mh4n::GlowNow() > 0 ||
                                   mh4n::FieldNow() > 0 ||
                                   mh4n::edge_smooth.load(std::memory_order_relaxed) > 0)) {
            ++focus_reports_;
            MH4N_LOG(Info, kLog, "Relieve 3D: pase en {} de {} cuadros ({} al mostrar), {} sin hacer{}{}; profundidad {}; "
                     "sujeto {:.5f}; {} dibujos movidos; inclinación {:.2f}, {:.2f}",
                     focus_runs_, focus_frames_, focus_runs_late_, focus_missed_, *focus_miss_ ? ": " : "", focus_miss_,
                     focus_reversed_ ? "invertida" : "normal", eye_focus_, eye_draws_, eye_tilt_x_, eye_tilt_y_);
        }
        focus_frames_ = focus_runs_ = focus_runs_late_ = focus_missed_ = eye_draws_ = 0;
        focus_miss_ = "";
    }
    rhi::Rect focus_rect_{};
    std::shared_ptr<rhi::Image> focus_copy_;
    std::map<rhi::Format,std::shared_ptr<rhi::Pipeline>> focus_pipelines_;
    std::unique_ptr<rhi::BindingArena> focus_arena_;
    std::vector<u32> focus_vs_, focus_fs_;

    static rhi::BindingSetDesc SceneSetDesc() {
        rhi::BindingSetDesc d;
        d.slots={{0,rhi::BindingType::SampledImage},{1,rhi::BindingType::SampledImage},{2,rhi::BindingType::UniformBuffer}};
        return d;
    }

    // What every pass here takes (std140: an ivec4 and two vec4).
    struct alignas(16) SceneUniform {
        s32 rect[4];
        float effect[4];
        float extra[4];
    };

    // `params` in the uniform ring: its offset there.
    std::optional<u64> SceneUniformAt(const SceneUniform& params) {
        const auto alignment=std::max<u64>(backend_->Caps().uniform_buffer_offset_alignment,256);
        auto alloc=vs_ring_->Map(sizeof(params),alignment);
        if (!alloc.ok()) return std::nullopt;
        std::memcpy(alloc->data.data(),&params,sizeof(params));
        vs_ring_->GetBuffer()->Flush(alloc->offset,sizeof(params));
        if (!vs_ring_->Commit(sizeof(params)).ok()) return std::nullopt;
        return alloc->offset;
    }

    rhi::Pipeline* ScenePipeline(rhi::Format format) {
        auto [it,fresh]=focus_pipelines_.try_emplace(format);
        if (!fresh) return it->second.get();
        if (focus_fs_.empty()) {
            std::string error;
            if ((focus_vs_.empty() && !shader::CompileGlslToSpirv(kScreenVertexGlsl,focus_vs_,error)) ||
                !fragment::CompileFragmentGlslToSpirv(kZaxSceneFragment,focus_fs_,error)) {
                MH4N_LOG(Error,kLog,"scene focus shaders: {}",error);
                return nullptr;
            }
        }
        rhi::GraphicsPipelineDesc d;
        d.vertex.spirv=focus_vs_;
        d.fragment.spirv=focus_fs_;
        d.topology=rhi::Topology::TriangleList;
        d.color_format=format;
        d.sets={SceneSetDesc()};
        d.name="MH4U scene focus";
        auto pipeline=backend_->CreateGraphicsPipeline(d);
        if (!pipeline.ok()) {
            MH4N_LOG(Error,kLog,"scene focus pipeline: {}",pipeline.error());
            return nullptr;
        }
        if (!focus_arena_) focus_arena_=std::make_unique<rhi::BindingArena>(backend_);
        it->second=*pipeline;
        return it->second.get();
    }

    // ---- The glow (zax_scene_fragment.h says what each step does). Its small image is one texel for each four by four
    // pixels of the console's screen, whatever the internal resolution: the top screen's is 60 by 100, and the three
    // steps on it cost less than one sample a pixel of the picture did.
    std::array<std::shared_ptr<rhi::Image>,2> glow_images_{};   // the bright parts and the light; the gaussian's other half
    std::shared_ptr<rhi::Sampler> glow_sampler_;
    std::shared_ptr<rhi::Pipeline> glow_bright_pipeline_, glow_spread_pipeline_;
    std::map<rhi::Format,std::shared_ptr<rhi::Pipeline>> glow_lay_pipelines_;
    std::vector<u32> glow_bright_fs_, glow_spread_fs_, glow_lay_fs_;
    bool glow_failed_ = false;
    u32 glow_logs_ = 0, field_logs_ = 0;

    static rhi::BindingSetDesc GlowLaySetDesc() {
        rhi::BindingSetDesc d;
        d.slots={{0,rhi::BindingType::SampledImage},{1,rhi::BindingType::Sampler},{2,rhi::BindingType::UniformBuffer}};
        return d;
    }

    // The glow's pipelines and sampler (the one that lays the light over the picture is the target's format's). Null
    // when the device does not take one of them: said once, and the picture stays as the game drew it.
    rhi::Pipeline* GlowLayPipeline(rhi::Format format) {
        if (glow_failed_) return nullptr;
        const auto failed=[this](const char* what,const std::string& why) {
            MH4N_LOG(Error,kLog,"glow {}: {}",what,why);
            glow_failed_=true;
            return static_cast<rhi::Pipeline*>(nullptr);
        };
        std::string error;
        if (focus_vs_.empty() && !shader::CompileGlslToSpirv(kScreenVertexGlsl,focus_vs_,error)) return failed("shaders",error);
        if (!glow_bright_pipeline_ || !glow_spread_pipeline_) {
            if (!fragment::CompileFragmentGlslToSpirv(kZaxGlowBrightFragment,glow_bright_fs_,error) ||
                !fragment::CompileFragmentGlslToSpirv(kZaxGlowSpreadFragment,glow_spread_fs_,error) ||
                !fragment::CompileFragmentGlslToSpirv(kZaxGlowLayFragment,glow_lay_fs_,error)) return failed("shaders",error);
            rhi::GraphicsPipelineDesc d;
            d.vertex.spirv=focus_vs_;
            d.topology=rhi::Topology::TriangleList;
            d.color_format=rhi::Format::Rgba8Unorm;
            d.sets={SceneSetDesc()};
            d.fragment.spirv=glow_bright_fs_;
            d.name="MH4U glow bright";
            auto bright=backend_->CreateGraphicsPipeline(d);
            if (!bright.ok()) return failed("pipeline",bright.error());
            d.fragment.spirv=glow_spread_fs_;
            d.name="MH4U glow spread";
            auto spread=backend_->CreateGraphicsPipeline(d);
            if (!spread.ok()) return failed("pipeline",spread.error());
            glow_bright_pipeline_=*bright;
            glow_spread_pipeline_=*spread;
        }
        if (!glow_sampler_) {
            rhi::SamplerDesc d;   // (linear, clamped to the edge)
            d.mip_filter=rhi::Filter::Nearest;
            d.max_lod=0.0f;
            auto sampler=backend_->CreateSampler(d);
            if (!sampler.ok()) return failed("sampler",sampler.error());
            glow_sampler_=*sampler;
        }
        auto [it,fresh]=glow_lay_pipelines_.try_emplace(format);
        if (!fresh) return it->second.get();
        rhi::GraphicsPipelineDesc d;
        d.vertex.spirv=focus_vs_;
        d.fragment.spirv=glow_lay_fs_;
        d.topology=rhi::Topology::TriangleList;
        d.color_format=format;
        // out = picture + light * (1 - picture): never past white, and the picture's alpha left as it is
        d.state.blend_enabled=true;
        d.state.src_color=rhi::BlendFactor::OneMinusDstColor;
        d.state.dst_color=rhi::BlendFactor::One;
        d.state.src_alpha=rhi::BlendFactor::Zero;
        d.state.dst_alpha=rhi::BlendFactor::One;
        d.state.color_write_mask=rhi::kWriteRed|rhi::kWriteGreen|rhi::kWriteBlue;
        d.sets={GlowLaySetDesc()};
        d.name="MH4U glow lay";
        auto pipeline=backend_->CreateGraphicsPipeline(d);
        if (!pipeline.ok()) {
            glow_lay_pipelines_.erase(it);
            return failed("pipeline",pipeline.error());
        }
        if (!focus_arena_) focus_arena_=std::make_unique<rhi::BindingArena>(backend_);
        it->second=*pipeline;
        return it->second.get();
    }

    // One triangle over the whole of a small image, reading `from`.
    bool RecordGlowStep(rhi::Pipeline& pipeline, rhi::Image& to, const rhi::Image& from, const SceneUniform& params) {
        const std::optional<u64> at=SceneUniformAt(params);
        if (!at) return false;
        auto set=focus_arena_->Acquire(SceneSetDesc());
        if (!set.ok()) return false;
        if (!(**set).SetSampledImage(0,from,rhi::ImageView::Sampled).ok() ||
            !(**set).SetSampledImage(1,from,rhi::ImageView::Sampled).ok() ||
            !(**set).SetUniformBuffer(2,*vs_ring_->GetBuffer(),*at,sizeof(params)).ok()) return false;
        const rhi::Rect whole{0,0,to.Width(),to.Height()};
        rhi::TargetPassDesc pass;
        pass.color=&to;
        pass.color_load=rhi::LoadOp::DontCare;
        pass.area=whole;
        rec_->BeginTargetPass(pass);
        rec_->SetPipeline(pipeline);
        rec_->Bind(**set,0);
        rec_->SetViewport(rhi::Viewport{0,0,static_cast<float>(whole.width),static_cast<float>(whole.height),0,1});
        rec_->SetScissor(whole);
        rec_->Draw(3);
        rec_->EndPass();
        return true;
    }

    // The light of `area` of the world's picture, in the recording and before the pass that lays it: the set that pass
    // binds (GlowLaySetDesc), null when it could not be made (the picture then stays without it). `amount`: the bar's,
    // 1 to 100: how far the light spreads and how strong it is laid.
    rhi::BindingSet* RecordGlow(Target& color, const rhi::Rect& area, int amount) {
        const u32 cell=std::max<u32>(1u,color.scale.quarters);   // (four of the console's pixels, in the picture's)
        const u32 gw=(area.width+cell-1)/cell, gh=(area.height+cell-1)/cell;
        if (gw==0 || gh==0) return nullptr;
        bool fresh=false;
        for (std::shared_ptr<rhi::Image>& image : glow_images_) {
            if (image && image->Width()==gw && image->Height()==gh) continue;
            rhi::ImageDesc d;
            d.width=gw;
            d.height=gh;
            d.format=rhi::Format::Rgba8Unorm;
            d.name="glow";
            auto made=backend_->CreateImage(d);
            if (!made.ok()) return nullptr;
            if (image) retire_after_submit_.push_back(std::move(image));
            image=*made;
            fresh=true;
        }
        const float a=std::clamp(static_cast<float>(amount)*0.01f,0.0f,1.0f);
        const float sigma=1.2f+1.6f*a;       // in small texels: 5 to 11 of the console's pixels
        // (0.4.40) the bar from nothing: 1 a faint light, 100 a strong one (0.30 to 0.70 before, from its first step). The
        // light itself as in 0.4.39 (0.4.41: 0.4.40's more samples and last frame's share cost frames and left trails)
        const float strength=0.05f+0.75f*a;
        const u32 samples=std::min<u32>(cell,8u);
        if (fresh && glow_logs_<4) {   // (log.txt: once for each size the light is made at)
            ++glow_logs_;
            MH4N_LOG(Info,kLog,"Resplandor: luz en {}x{} (un texel por cada {}x{} píxeles de la imagen de {}x{}), "
                     "sigma {:.2f}, fuerza {:.2f}",gw,gh,cell,cell,area.width,area.height,sigma,strength);
        }
        const s32 right=area.x+static_cast<s32>(area.width)-1, bottom=area.y+static_cast<s32>(area.height)-1;
        const s32 last_x=static_cast<s32>(gw)-1, last_y=static_cast<s32>(gh)-1;
        const SceneUniform bright{{area.x,area.y,right,bottom},{static_cast<float>(cell),static_cast<float>(samples),0.f,0.f},{}};
        const SceneUniform rows{{0,0,last_x,last_y},{1.f,0.f,sigma,0.f},{}};
        const SceneUniform columns{{0,0,last_x,last_y},{0.f,1.f,sigma,0.f},{}};
        if (!RecordGlowStep(*glow_bright_pipeline_,*glow_images_[0],*color.image,bright) ||
            !RecordGlowStep(*glow_spread_pipeline_,*glow_images_[1],*glow_images_[0],rows) ||
            !RecordGlowStep(*glow_spread_pipeline_,*glow_images_[0],*glow_images_[1],columns)) return nullptr;
        const SceneUniform lay{{area.x,area.y,right,bottom},
                               {1.0f/static_cast<float>(gw*cell),1.0f/static_cast<float>(gh*cell),strength,0.f},{}};
        const std::optional<u64> at=SceneUniformAt(lay);
        if (!at) return nullptr;
        auto set=focus_arena_->Acquire(GlowLaySetDesc());
        if (!set.ok()) return nullptr;
        if (!(**set).SetSampledImage(0,*glow_images_[0],rhi::ImageView::Sampled).ok() ||
            !(**set).SetSampler(1,*glow_sampler_).ok() ||
            !(**set).SetUniformBuffer(2,*vs_ring_->GetBuffer(),*at,sizeof(lay)).ok()) return nullptr;
        return *set;
    }

    // The depth of field's input, in the recording and before the pass that draws it: the picture copied (the pass
    // reads the pixels around each one while it writes them) and the set that pass binds (SceneSetDesc); null when it
    // could not be made.
    rhi::BindingSet* RecordFieldInput(Target& color, Target& depth, const rhi::Rect& area, int blur) {
        const u32 width=color.image->Width(),height=color.image->Height();
        const auto format=color.image->GetFormat();
        if (!focus_copy_ || focus_copy_->Width()!=width || focus_copy_->Height()!=height || focus_copy_->GetFormat()!=format) {
            rhi::ImageDesc d;
            d.width=width;
            d.height=height;
            d.format=format;
            d.name="scene focus input";
            auto image=backend_->CreateImage(d);
            if (!image.ok()) return nullptr;
            if (focus_copy_) retire_after_submit_.push_back(std::move(focus_copy_));
            focus_copy_=*image;
        }
        const SceneUniform params{{area.x,area.y,area.x+static_cast<s32>(area.width)-1,area.y+static_cast<s32>(area.height)-1},
                                  {0.f,static_cast<float>(mh4n::scene_tier.load(std::memory_order_relaxed)),
                                   focus_reversed_?1.f:0.f,color.scale.factor()},
                                  {0.f,static_cast<float>(blur)*0.01f,eye_focus_,0.f}};
        if (eye_focus_>0.0f && field_logs_<1) {
            ++field_logs_;
            MH4N_LOG(Info,kLog,"Profundidad de campo: planos contra el sujeto que mide la sonda ({:.5f}), una vez por cuadro",eye_focus_);
        }
        const std::optional<u64> at=SceneUniformAt(params);
        if (!at) return nullptr;
        auto set=focus_arena_->Acquire(SceneSetDesc());
        if (!set.ok()) return nullptr;
        CopyRects(*color.image,*focus_copy_,{area});
        if (!(**set).SetSampledImage(0,*focus_copy_,rhi::ImageView::Sampled).ok() ||
            !(**set).SetSampledImage(1,*depth.image,rhi::ImageView::Depth).ok() ||
            !(**set).SetUniformBuffer(2,*vs_ring_->GetBuffer(),*at,sizeof(params)).ok()) return nullptr;
        return *set;
    }

    // ---- The edge smoothing (0.4.52; zax_scene_fragment.h says what it does). One triangle over the world's picture, from
    // a copy of it, before the HUD. Its own switch (mh4n::edge_smooth), off as the app comes: nothing of it runs then.
    std::map<rhi::Format,std::shared_ptr<rhi::Pipeline>> edge_pipelines_;
    std::vector<u32> edge_fs_;
    bool edge_failed_ = false;
    u32 edge_logs_ = 0;

    // Null when the device does not take it: said once, and the picture stays as the game drew it.
    rhi::Pipeline* EdgePipeline(rhi::Format format) {
        if (edge_failed_) return nullptr;
        if (const auto found=edge_pipelines_.find(format); found!=edge_pipelines_.end()) return found->second.get();
        const auto failed=[this](const char* what,const std::string& why) {
            MH4N_LOG(Error,kLog,"edge smoothing {}: {}",what,why);
            edge_failed_=true;
            return static_cast<rhi::Pipeline*>(nullptr);
        };
        std::string error;
        if (focus_vs_.empty() && !shader::CompileGlslToSpirv(kScreenVertexGlsl,focus_vs_,error)) return failed("shaders",error);
        if (edge_fs_.empty() && !fragment::CompileFragmentGlslToSpirv(kZaxEdgeFragment,edge_fs_,error)) return failed("shaders",error);
        rhi::GraphicsPipelineDesc d;
        d.vertex.spirv=focus_vs_;
        d.fragment.spirv=edge_fs_;
        d.topology=rhi::Topology::TriangleList;
        d.color_format=format;
        d.sets={SceneSetDesc()};
        d.name="MH4U edge smoothing";
        auto pipeline=backend_->CreateGraphicsPipeline(d);
        if (!pipeline.ok()) return failed("pipeline",pipeline.error());
        if (!focus_arena_) focus_arena_=std::make_unique<rhi::BindingArena>(backend_);
        edge_pipelines_[format]=*pipeline;
        return pipeline->get();
    }

    // The edge smoothing's input, in the recording and before the pass that draws it: the picture copied (the pass reads
    // the pixels around each one while it writes them: the depth of field's same copy) and the set that pass binds
    // (SceneSetDesc); null when it could not be made.
    rhi::BindingSet* RecordEdgeInput(Target& color, const rhi::Rect& area) {
        const u32 width=color.image->Width(),height=color.image->Height();
        const auto format=color.image->GetFormat();
        if (!focus_copy_ || focus_copy_->Width()!=width || focus_copy_->Height()!=height || focus_copy_->GetFormat()!=format) {
            rhi::ImageDesc d;
            d.width=width;
            d.height=height;
            d.format=format;
            d.name="scene focus input";
            auto image=backend_->CreateImage(d);
            if (!image.ok()) return nullptr;
            if (focus_copy_) retire_after_submit_.push_back(std::move(focus_copy_));
            focus_copy_=*image;
        }
        // (the whole of a step's part; half of a lone pixel's: the game's fine textures keep their grain)
        const SceneUniform params{{area.x,area.y,area.x+static_cast<s32>(area.width)-1,area.y+static_cast<s32>(area.height)-1},
                                  {1.0f,0.5f,0.f,0.f},{}};
        const std::optional<u64> at=SceneUniformAt(params);
        if (!at) return nullptr;
        auto set=focus_arena_->Acquire(SceneSetDesc());
        if (!set.ok()) return nullptr;
        CopyRects(*color.image,*focus_copy_,{area});
        if (!(**set).SetSampledImage(0,*focus_copy_,rhi::ImageView::Sampled).ok() ||
            !(**set).SetSampledImage(1,*focus_copy_,rhi::ImageView::Sampled).ok() ||
            !(**set).SetUniformBuffer(2,*vs_ring_->GetBuffer(),*at,sizeof(params)).ok()) return nullptr;
        return *set;
    }

    void ApplySceneEffects(bool transfer=false) {
        const u32 address=focus_color_;
        focus_color_=kFocusDone;
        const int focus=mh4n::scene_focus.load(std::memory_order_relaxed);
        const bool edge=mh4n::edge_smooth.load(std::memory_order_relaxed)>0;
        const int deep_glow=mh4n::GlowNow();
        const int deep_blur=mh4n::FieldNow();
        if (!focus && !deep_glow && !deep_blur && !edge) return;
        FocusVote();
        Target* color=nullptr;
        Target* depth=nullptr;
        for (const auto& t : targets_) {
            if (t->stale || !t->image) continue;
            if (t->depth) {
                if (t->image->Id()==focus_depth_ && !t->clear_pending) depth=t.get();
            } else if (!t->shadow && t->paddr==address && (!color || t->drawn>color->drawn)) {
                color=t.get();
            }
        }
        // (at the transfer too when world effects, smoke or sparks, came after the last draw that wrote depth: the HUD
        // is drawn without a depth test, so it has already set the pass off before itself. Leaving those frames out
        // switched the relief off and on from one frame to the next: a flicker.)
        // (the edge smoothing reads the picture alone: it goes on without the depth. The relief, the glow and the depth of
        // field take the depth as well, of the picture's size: without it they are left out, as before.)
        if (!color || (!depth && !edge)) { ++focus_missed_; focus_miss_ = "sin destino"; return; }
        const u32 width=color->image->Width(),height=color->image->Height();
        const bool deep=depth && depth->image->Width()==width && depth->image->Height()==height;
        if (!deep && !edge) { ++focus_missed_; focus_miss_ = "tamaños"; return; }
        const int glow=deep ? deep_glow : 0;
        const int blur=deep ? deep_blur : 0;
        auto clipped=Intersect(focus_rect_,WholeImage(*color));
        if (!clipped) { ++focus_missed_; focus_miss_ = "área"; return; }
        const auto area=*clipped;
        eye_target_=color->paddr;
        if (!glow && !blur && !edge) {
            // The relief alone: only its subject is measured; the picture stays as the game drew it. (At the transfer:
            // DrawImpl leaves the pass open for the HUD.)
            // (Motor Zax 135, after a Samsung's log: «pase en 600 de 600 cuadros… 0 dibujos movidos; inclinación 0.00»)
            // with the phone held level nothing moves (FillEye), yet each probe ended the frame's pass: on a tiled GPU
            // (Mali) the whole picture and its depth stored and loaded again. Level, the subject is measured one frame in
            // 30, enough to have it ready when the phone tilts.
            if (eye_focus_ > 0.0f && std::abs(eye_tilt_x_) < 0.001f && std::abs(eye_tilt_y_) < 0.001f &&
                ++focus_level_skips_ % 30 != 0)
                return;
            FlushHeldCpuDraw();
            EnsureRecording();
            composer_->EndPass(*rec_);
            RecordFocusProbe(*depth,area);
            ++focus_runs_;
            if (transfer) ++focus_runs_late_;
            return;
        }
        const auto format=color->image->GetFormat();
        rhi::Pipeline* const field=blur ? ScenePipeline(format) : nullptr;
        rhi::Pipeline* const lay=glow ? GlowLayPipeline(format) : nullptr;
        rhi::Pipeline* const smooth=edge ? EdgePipeline(format) : nullptr;
        if (!field && !lay && !smooth) { ++focus_missed_; focus_miss_ = "sombreador"; return; }
        FlushHeldCpuDraw();
        EnsureRecording();
        composer_->EndPass(*rec_);
        // (the depth of field's planes are measured against the same subject as the relief's: its probe, once a frame)
        if (deep && (focus || field)) RecordFocusProbe(*depth,area);
        ScreenRead(*color,area,"scene focus");
        ScreenWrite(*color,area,nullptr,false,"scene focus");
        composer_->EndPass(*rec_);
        bool wrote=false;
        if (smooth) {
            // First, on the picture as the game drew it: what the glow and the depth of field take is smooth already.
            if (rhi::BindingSet* const edges=RecordEdgeInput(*color,area)) {
                rhi::TargetPassDesc pass;
                pass.color=color->image.get();
                pass.color_load=rhi::LoadOp::Load;
                pass.area=area;
                rec_->BeginTargetPass(pass);
                rec_->SetPipeline(*smooth);
                rec_->Bind(*edges,0);
                rec_->SetViewport(rhi::Viewport{0,0,static_cast<float>(width),static_cast<float>(height),0,1});
                rec_->SetScissor(area);
                rec_->Draw(3);
                rec_->EndPass();
                wrote=true;
                if (edge_logs_<1) {   // (log.txt: once)
                    ++edge_logs_;
                    MH4N_LOG(Info,kLog,"Suavizado de bordes del motor: un pase sobre la imagen del mundo ({}x{}), antes del HUD",
                             area.width,area.height);
                }
            }
        }
        // What the picture's pass binds is made before it: no image changes its use inside a pass.
        rhi::BindingSet* const light=lay ? RecordGlow(*color,area,glow) : nullptr;
        rhi::BindingSet* const soft=field ? RecordFieldInput(*color,*depth,area,blur) : nullptr;
        dynamic_applied_=false;
        if (!soft && !light && !wrote) return;
        if (soft || light) {
            rhi::TargetPassDesc pass;
            pass.color=color->image.get();
            pass.color_load=rhi::LoadOp::Load;
            pass.area=area;
            rec_->BeginTargetPass(pass);
            if (soft) {
                rec_->SetPipeline(*field);
                rec_->Bind(*soft,0);
                rec_->SetViewport(rhi::Viewport{0,0,static_cast<float>(width),static_cast<float>(height),0,1});
                rec_->SetScissor(area);
                rec_->Draw(3);
            }
            if (light) {
                // (over the softened picture, in the same pass: a tiled GPU keeps the picture in its tiles between the two)
                rec_->SetPipeline(*lay);
                rec_->Bind(*light,0);
                rec_->SetViewport(rhi::Viewport{0,0,static_cast<float>(width),static_cast<float>(height),0,1});
                rec_->SetScissor(area);
                rec_->Draw(3);
            }
            rec_->EndPass();
        }
        color->gpu_dirty=true;
        MarkDirty(*color,area,color->scale);
        ++focus_runs_;
        if (transfer) ++focus_runs_late_;
    }
