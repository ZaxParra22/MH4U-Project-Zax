// Included in hooks.cpp's private namespace. Addresses are relative to live game owners.
// The Android UI sees a generation and the board geometry. All guest reads/writes run on
// the game thread and occur before the stock menu handles this frame's confirm edge.
enum class CursorKind { None, Start, BoxList, BoxGrid, Pouch, Supply, Rewards, Shop, Options, OptionValue, ShopRoot, Workshop, Catalogue, RewardMenu, BoxBoard };
struct MenuCursor {
    CursorKind kind{};
    u32 owner{}, x{}, y{};
    int cols{}, rows{}, col{}, row{}, page{}, bytes{1};
    u32 enabled{~0u};
    int arrows=0;
    bool operator==(const MenuCursor&) const = default;
    bool valid() const {
        return owner && y && cols>0 && cols<=12 && rows>0 && rows<=32 &&
            row>=0 && row<rows && col>=0 && col<cols && (cols==1 || x);
    }
    bool accepts(int target) const {
        if(kind==CursorKind::OptionValue && target<0)
            return (target==-2 && (arrows&1)) || (target==-3 && (arrows&2));
        return valid() && target>=0 && target<cols*rows &&
            (cols>1 || (enabled & (1u<<target))!=0);
    }
};

MenuCursor menu_cursor;
std::mutex menu_cursor_mutex;
int menu_cursor_serial=1, menu_pending_serial=0, menu_pending_index=-1;

int ReadCursorField(RCtx* ctx,u32 address,int bytes) {
    return bytes==1 ? rd8(ctx,address) : rd16(ctx,address);
}
MenuCursor CursorFields(RCtx* ctx,CursorKind kind,u32 owner,u32 x,u32 y,
                        int cols,int rows,int page,int bytes=1) {
    MenuCursor cursor{};
    if(!owner || rows<=0 || rows>32 || cols<=0 || cols>12)return cursor;
    cursor.kind=kind;cursor.owner=owner;cursor.x=x;cursor.y=y;
    cursor.cols=cols;cursor.rows=rows;cursor.bytes=bytes;cursor.page=page;
    cursor.col=x?ReadCursorField(ctx,x,bytes):0;
    cursor.row=ReadCursorField(ctx,y,bytes);
    return cursor.valid()?cursor:MenuCursor{};
}

// -- The item box's 10x10 board on pages the table below does not know --------------------------------------------
// The Android side sees the board and tells which cell is lit (ObserveBoard). The pair of fields that follows that
// cell is looked for among the item-box controller's own; once a single pair has agreed on three cells in two
// columns and two rows the page answers to a touch (BoxBoard). A touch only moves the cursor: the Android side
// looks at the board again and confirms with the button itself, and a move the board did not follow (RefuseBoard)
// drops the pair for good.
struct BoardField { u32 offset; u8 form; };   // form: 0 u16 x,y  1 u16 y,x  2 u8 x,y  3 u8 y,x
struct BoardLearn {
    u32 key=~0u;
    std::vector<BoardField> fields;
    int sights=0, last=-1;
    u32 cols=0, rows=0;
    bool known() const {
        return fields.size()==1 && sights>=3 && (cols&(cols-1))!=0 && (rows&(rows-1))!=0;
    }
};
BoardLearn board_learn;
std::vector<BoardField> board_refused;
std::unordered_map<u32,BoardField> board_known;   // page -> its pair, for the next visit
std::mutex board_mutex;
int board_seen_col=-1, board_seen_row=-1;
bool board_seen_fresh=false, board_refuse=false;
constexpr u32 BOARD_BEFORE=0x400, BOARD_SPAN=0x1c00;   // around the controller (its board is at +0x1148)

bool BoardFieldIs(RCtx* ctx,u32 base,const BoardField& f,int col,int row) {
    const u32 at=base+f.offset;
    const int a=f.form<2?static_cast<int>(rd16(ctx,at)):static_cast<int>(rd8(ctx,at));
    const int b=f.form<2?static_cast<int>(rd16(ctx,at+2)):static_cast<int>(rd8(ctx,at+1));
    return (f.form&1) ? a==row && b==col : a==col && b==row;
}
bool BoardFieldRefused(const BoardField& f) {
    for(const BoardField& r:board_refused)if(r.offset==f.offset && r.form==f.form)return true;
    return false;
}
MenuCursor LearnedBoard(RCtx* ctx,u32 box,u32 key) {
    int col,row;bool fresh,refuse;
    {
        std::lock_guard lock(board_mutex);
        col=board_seen_col;row=board_seen_row;fresh=board_seen_fresh;refuse=board_refuse;
        board_seen_fresh=board_refuse=false;
    }
    BoardLearn& l=board_learn;
    const u32 base=box-BOARD_BEFORE;
    if(l.key!=key){
        l=BoardLearn{};l.key=key;
        if(const auto it=board_known.find(key);it!=board_known.end()){
            l.fields={it->second};l.sights=3;l.cols=l.rows=3;
        }else{
            // (0.4.40) Zax: "el baúl de equipamiento… que sea así de rápido como el de objetos". The other boards of the
            // item-box controller (the equipment box's pages among them) are tried first with Take Items' own pair
            // (+0x1148+16, u16 x then y): answered at once while it holds a cell; the picture still confirms each move,
            // and a move it does not follow drops the pair and the board is learned as before.
            const BoardField prior{BOARD_BEFORE+0x1148+16,0};
            const int x=rd16(ctx,base+prior.offset),y=rd16(ctx,base+prior.offset+2);
            if(!BoardFieldRefused(prior) && x>=0 && x<10 && y>=0 && y<10){
                l.fields={prior};l.sights=3;l.cols=l.rows=3;
                LogInfo("menu: the item box's board on page {:06X}: tried with Take Items' pair (at {}, {})",key,x,y);
            }
        }
    }
    if(refuse && l.known()){
        board_refused.push_back(l.fields[0]);board_known.erase(key);
        l=BoardLearn{};l.key=key;
    }
    if(fresh && col>=0 && col<10 && row>=0 && row<10){
        const int cell=row*10+col;
        if(l.sights==0){
            for(u32 o=0;o+4<=BOARD_SPAN;++o)for(u8 form=0;form<4;++form){
                if(form<2 && (o&1))continue;
                const BoardField f{o,form};
                if(BoardFieldIs(ctx,base,f,col,row) && !BoardFieldRefused(f))l.fields.push_back(f);
            }
            l.sights=1;l.cols=1u<<col;l.rows=1u<<row;l.last=cell;
        }else{
            std::erase_if(l.fields,[&](const BoardField& f){return !BoardFieldIs(ctx,base,f,col,row);});
            if(cell!=l.last){++l.sights;l.cols|=1u<<col;l.rows|=1u<<row;l.last=cell;}
            if(l.fields.empty()){board_known.erase(key);l=BoardLearn{};l.key=key;}
        }
        if(l.known() && !board_known.count(key)){
            board_known[key]=l.fields[0];
            LogInfo("menu: the item box's board on page {:06X} follows +{:X} (form {})",key,
                    l.fields[0].offset-BOARD_BEFORE,l.fields[0].form);
        }
    }
    if(!l.known())return {};
    const BoardField f=l.fields[0];
    const u32 a=base+f.offset,b=a+(f.form<2?2:1);
    return CursorFields(ctx,CursorKind::BoxBoard,box,(f.form&1)?b:a,(f.form&1)?a:b,10,10,
                        static_cast<int>(key&0xffff),f.form<2?2:1);
}
void BoardObserved(int col,int row) {
    std::lock_guard lock(board_mutex);
    board_seen_col=col;board_seen_row=row;board_seen_fresh=true;
}
void BoardRefused() {
    std::lock_guard lock(board_mutex);
    board_refuse=true;
}

MenuCursor ReadMenuCursor(RCtx* ctx,const GameState& state,int context) {
    if(!(context & 0x1f00) || state.menu!=1 || state.front_end ||
       (OneScreen::ConfirmationOpen(ctx) || (box_full_window.Known() && rd8(ctx,box_full_window+4))))return {};
    if(GAME_MENU.Known() && rd8(ctx,GAME_MENU+4)){
        if(rd8(ctx,GAME_MENU)==0 && rd8(ctx,GAME_MENU+11)==0){
            // 005f7550 reads count, 005f757c writes row. 005f6df4 and 005f6e0c
            // check both the page and its row before 00600630 resolves the command.
            int rows=rd16(ctx,GAME_MENU+12),page=rd8(ctx,GAME_MENU+17);
            if(page>1 || rows>8 || !rd8(ctx,GAME_MENU+0x2a+24*page))return {};
            auto c=CursorFields(ctx,CursorKind::Start,GAME_MENU,0,GAME_MENU+20,1,rows,page,2);
            c.enabled=0;
            for(int i=0;i<rows;i++)if(rd8(ctx,GAME_MENU+0xa2+24*i))c.enabled|=1u<<i;
            return c;
        }
        if(rd8(ctx,GAME_MENU)==1 && rd8(ctx,GAME_MENU+10)==4 && rd8(ctx,GAME_MENU+1)<=1 &&
           rd8(ctx,GAME_MENU+0x1ee)==8 && rd8(ctx,GAME_MENU+0x1f2)==4){
            int page=rd8(ctx,GAME_MENU+0x1f0),rows=rd8(ctx,GAME_MENU+0x1f1);
            int row=rd8(ctx,GAME_MENU+0x1ef);
            if(page>3 || rows<1 || rows>8 || row>=rows || static_cast<u32>(page*8+row)!=rd16(ctx,GAME_MENU+0x1ec))return {};
            auto c=CursorFields(ctx,CursorKind::Options,GAME_MENU,0,GAME_MENU+0x1ef,1,rows,page);
            c.enabled=0;
            for(int i=0;i<rows;i++)if(page*8+i<25 && rd8(ctx,GAME_MENU+0xa2+24*i))c.enabled|=1u<<i;
            if(rd8(ctx,GAME_MENU+1)==1){
                c.kind=CursorKind::OptionValue;c.enabled=1u<<row;c.arrows=rd8(ctx,GAME_MENU+0x311)&3;
            }
            return c;
        }
        return {};
    }
    if(state.place==GameState::PLACE_TOWN && LOBBY.Known()){
        u32 lobby=rd32(ctx,LOBBY);
        if(!HeapPointer(lobby) || rd32(ctx,lobby)!=VT_CLBMAIN || rd16(ctx,lobby+0x9788+0x4e))return {};
        const int mode=rd8(ctx,lobby+0x9788);
        if(mode==4 || mode==5){
            // The workshop dispatches its main and category lists to the same
            // controller. Its confirm handler reads the absolute index before it
            // updates that index from the page and visible row.
            const u32 owner=lobby+0xb708;
            const int stage=rd8(ctx,owner+(mode==5?0xae9:0));
            // (0.4.65, Zax's video of the Smithy) the port's list of who to dress (zax_smithy_looks.h: the Smithy in its
            // state 3, the menu's own cursor at +0x20) answers a tap as the game's lists do: it took none, only A
            const bool ours=mode==4 && stage==3 && SmithyTree::EntryListUp();
            if(stage!=1 && !(mode==4 && stage==2) && !ours)return {};
            const u32 list=owner+(stage==2?0x38:0x20);
            const int page=rd8(ctx,list),pages=rd8(ctx,list+2),rows=rd8(ctx,list+3);
            const int row=rd8(ctx,list+1);
            // (0.4.65) The absolute index (+4) is brought up to date by the game's confirm: after B from a line's own list
            // (Adornos' two) and with the cursor on the port's line it lags the row for seconds, and the menu took no tap
            // meanwhile (Zax's video: taps on the lines did nothing, then one opened another line). A tap writes the
            // index with the row (ApplyMenuCursor), so the menu is direct with any index the game left
            if(rows<1 || rows>8 || pages<1 || page>=pages || rows*pages>32 || row>=rows ||
               rd16(ctx,list+4)>=static_cast<u32>(rows*pages))return {};
            const int parent=stage==2?rd16(ctx,owner+0x24):0;
            auto c=CursorFields(ctx,CursorKind::Workshop,list,0,list+1,1,rows,
                                (mode<<24)|(stage<<20)|(parent<<8)|page);
            c.enabled=(~rd32(ctx,list+20))>>(rows*page);
            return c;
        }
        if(mode==3){
            const u32 owner=lobby+0xa5d0;
            const int stage=rd8(ctx,owner);
            if(stage==2){
                const u32 list=owner+8;
                auto c=CursorFields(ctx,CursorKind::Catalogue,list,0,list+4,1,rd16(ctx,list+14),0,2);
                c.enabled=~rd32(ctx,list+8);return c;
            }
            if(stage==3){
                const int page=rd8(ctx,owner+0x4a),pages=rd8(ctx,owner+0x4b);
                if(pages==0 || page>=pages)return {};
                return CursorFields(ctx,CursorKind::Catalogue,owner,0,owner+0x48,1,
                                    rd8(ctx,owner+0x49),((1+rd16(ctx,owner+12))<<8)|page);
            }
            return {};
        }
        if(rd8(ctx,lobby+0x9788)==2){
            const u32 shop=lobby+0xa3b8;
            if((rd8(ctx,shop)==3 || rd8(ctx,shop)==4) && rd8(ctx,shop+1)==0){
                const int rows=rd16(ctx,shop+0x14),page=rd16(ctx,shop+0xa),pages=rd16(ctx,shop+0xc);
                if(rows<1 || rows>8 || pages<1 || page>=pages)return {};
                return CursorFields(ctx,CursorKind::Shop,shop,0,shop+8,1,rows,(rd8(ctx,shop)<<16)|page,2);
            }
            if(rd8(ctx,shop)==2){
                int n=rd16(ctx,shop+0x32);
                if(n<1 || n>8)return {};
                auto c=CursorFields(ctx,CursorKind::ShopRoot,shop,0,shop+0x28,1,n,0,2);
                c.enabled=~rd32(ctx,shop+0x2c);
                return c;
            }
            return {};
        }
        if(rd8(ctx,lobby+0x9788)!=6)return {};  // dispatcher 009eccd4[6]
        u32 box=lobby+0xe8b8;                  // 009c9ea8's local item-box controller
        if(rd8(ctx,box+3)==1)return {};
        const int stage=rd8(ctx,box);
        if(stage==1){                           // 00a46818 / 00a46a28: main and secondary lists
            const int depth=rd8(ctx,box+9);
            if(depth>1)return {};
            return CursorFields(ctx,CursorKind::BoxList,box,0,box+6+depth,1,
                                rd8(ctx,box+10+depth),depth?1+rd8(ctx,box+6):0);
        }
        if(stage==2 && rd8(ctx,box+1)==0){      // 00a20274, inventory list for Store Items
            return CursorFields(ctx,CursorKind::Pouch,box,0,box+20,1,8,rd8(ctx,box+22),2);
        }
        const u32 grid=box+0x1148;
        if(stage==3 && rd8(ctx,grid)==0){       // 00a34964: page*100 + y*10 + x on Take Items
            const auto c=CursorFields(ctx,CursorKind::BoxGrid,box,grid+16,grid+18,10,10,rd8(ctx,grid+2),2);
            if(c.valid())return c;
        }
        // any other page with the board, or that page when those fields do not hold a cell
        return LearnedBoard(ctx,box,static_cast<u32>(stage)<<16|rd8(ctx,box+1)<<8|rd8(ctx,grid));
    }
    if(state.place==GameState::PLACE_QUEST && (context&256) && QUEST_HOLDER.Known()){
        u32 holder=rd32(ctx,QUEST_HOLDER);
        if(!HeapPointer(holder) || !HeapPointer(rd32(ctx,holder+0xe054)))return {};
        // 0069f3a8 consumes x/y; 0069f56c and 0069f59c wrap at five/eight.
        return CursorFields(ctx,CursorKind::Supply,holder,holder+0xe007,holder+0xe008,8,5,0);
    }
    if(state.place==GameState::PLACE_QUEST && (context&(1024|2048)) && REWARDS_SCREEN.Known()){
        u32 screen=rd32(ctx,REWARDS_SCREEN);
        if(!HeapPointer(screen))return {};
        const int state_id=rd8(ctx,screen+4),sub=rd8(ctx,screen+5);
        if((state_id==1 || state_id==2) && sub==1)
            return CursorFields(ctx,CursorKind::RewardMenu,screen,0,screen+REWARDS_CURSOR,1,3,state_id);
        if((state_id==1 || state_id==2) && (sub==2 || sub==3))
            return CursorFields(ctx,CursorKind::Rewards,screen,screen+0x1ca,screen+0x1cb,8,6,4*state_id+sub);
    }
    return {};
}

void PublishMenuCursor(const MenuCursor& next) {
    std::lock_guard lock(menu_cursor_mutex);
    if(next==menu_cursor)return;
    menu_cursor=next;
    menu_cursor_serial=menu_cursor_serial==0x7fffffff?1:menu_cursor_serial+1;
    menu_pending_serial=0;
}
void ApplyMenuCursor(RCtx* ctx,u32 pad) {
    std::lock_guard lock(menu_cursor_mutex);
    if(!menu_pending_serial)return;
    const int serial=menu_pending_serial,target=menu_pending_index;
    menu_pending_serial=0;                      // one genuine confirm edge or no action
    if(serial!=menu_cursor_serial || !menu_cursor.accepts(target))return;
    const auto live=ReadMenuCursor(ctx,CurrentGameState(),context_actions.load(std::memory_order_relaxed));
    if(live!=menu_cursor || !live.accepts(target))return;
    // Never combine our tap with a simultaneous physical confirm, cancel or cursor move.
    if(rd32(ctx,pad+0x348)&0x33f)return;
    auto write=[&](u32 at,int value){
        if(live.bytes==1)wr8(ctx,at,static_cast<u8>(value));
        else wr16(ctx,at,static_cast<u16>(value));
    };
    if(live.kind==CursorKind::OptionValue){
        const int edge=target==-2?4:target==-3?8:0x10;
        wr32(ctx,pad+0x348,rd32(ctx,pad+0x348)|edge);return;
    }
    if(live.x)write(live.x,target%live.cols);
    write(live.y,target/live.cols);
    if(live.kind==CursorKind::BoxBoard)return;  // (moved only: the Android side confirms once the board shows it)
    if(live.kind==CursorKind::Workshop)wr16(ctx,live.owner+4,(live.page&255)*live.rows+target);
    if(live.kind==CursorKind::Shop)wr8(ctx,live.owner+0x1e,1);
    if(live.kind==CursorKind::Options)wr16(ctx,live.owner+0x1ec,live.page*8+target);
    if(live.kind==CursorKind::Start)wr8(ctx,live.owner+0x45c,1);
    if(live.kind==CursorKind::Supply)wr8(ctx,live.owner+0xe009,1);
    if(live.kind==CursorKind::Rewards || live.kind==CursorKind::RewardMenu)wr8(ctx,live.owner+REWARDS_REDRAW,1);
    wr32(ctx,pad+0x348,rd32(ctx,pad+0x348)|0x10);  // sMhPad's edge, consumed normally by the menu
}

int MenuCursorSnapshot(int* out) {
    std::lock_guard lock(menu_cursor_mutex);
    if(!menu_cursor.valid())return 0;
    out[0]=menu_cursor.cols;out[1]=menu_cursor.rows;
    out[2]=menu_cursor.row*menu_cursor.cols+menu_cursor.col;out[3]=static_cast<int>(menu_cursor.kind);
    return menu_cursor_serial;
}
bool MenuCursorRequest(int serial,int index) {
    std::lock_guard lock(menu_cursor_mutex);
    if(menu_pending_serial || serial!=menu_cursor_serial || !menu_cursor.accepts(index))return false;
    menu_pending_serial=serial;menu_pending_index=index;return true;
}
