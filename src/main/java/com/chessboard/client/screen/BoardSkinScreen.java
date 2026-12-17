package com.chessboard.client.screen;

import com.chessboard.network.ImportBoardPayload;

import com.chessboard.Config;
import com.chessboard.SkinData;
import com.chessboard.blockentity.ChessboardBlockEntity;
import com.chessboard.api.BoardGameLogic;
import com.chessboard.menu.BoardSkinMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import net.minecraft.client.gui.components.Tooltip;
import java.util.function.BooleanSupplier;

/** 308 × 224 工具面板。物品槽由原版容器管理，不与任何按钮或弹层重叠。 */
public class BoardSkinScreen extends AbstractContainerScreen<BoardSkinMenu> {
    private static final Identifier PANEL = Identifier.fromNamespaceAndPath("chessboard", "gui/workbench.png");
    private static final int W=308, H=224, TEXT=0xFF222222, MUTED=0xFF626262, WHITE=0xFFFFFFFF;
    private EditBox code;
    private BoardGameLogic logic;
    private int selected, confirmation=-1, remaining, copyTicks;
    private Action start, copy, reset, importButton;

    public BoardSkinScreen(BoardSkinMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, W, H);
    }

    private enum Kind { TAB, NORMAL, PRIMARY, LINK, SWITCH, CLOSE }

    /** 复用 Button 的焦点、键盘、点击声、旁白及工具提示，只替换外观。 */
    private final class Action extends Button {
        private final Kind kind;
        private final BooleanSupplier selectedNow;
        Action(int x,int y,int w,int h,String label,Kind kind,BooleanSupplier selectedNow,OnPress press,String help) {
            super(leftPos+x,topPos+y,w,h,Component.literal(label),press,DEFAULT_NARRATION);
            this.kind=kind;
            this.selectedNow=selectedNow;
            if (!help.isEmpty()) setTooltip(Tooltip.create(Component.literal(help)));
        }
        @Override protected void extractContents(GuiGraphicsExtractor g,int mx,int my,float partial) {
            int x=getX(), y=getY(), w=getWidth(), h=getHeight();
            boolean hover=active && isHoveredOrFocused(), chosen=selectedNow.getAsBoolean();
            boolean toggle=kind==Kind.SWITCH;
            int bg=switch (kind) {
                case PRIMARY -> hover ? 0xFF414141 : TEXT;
                case NORMAL -> chosen ? TEXT : hover ? 0xFFDCDCDC : 0xFFEDEDED;
                case CLOSE -> hover ? 0xFF484848 : 0;
                case LINK, TAB, SWITCH -> hover ? 0xFFF0F0F0 : 0;
            };
            boolean inverse=kind==Kind.PRIMARY || kind==Kind.CLOSE || (kind==Kind.NORMAL && chosen);
            int fg=!active ? 0xFF838383 : inverse ? WHITE : kind==Kind.TAB && !chosen ? MUTED : TEXT;
            if (!active) bg=0xFFF5F5F5;
            if (bg!=0) g.fill(x,y,x+w,y+h,bg);
            if (kind==Kind.CLOSE) {
                for (int i=-3;i<=3;i++) {
                    int a=x+w/2+i,b=y+h/2;
                    g.fill(a,b+i,a+1,b+i+1,fg);g.fill(a,b-i,a+1,b-i+1,fg);
                }
                return;
            }
            if (kind==Kind.TAB) g.fill(x,y+h-(chosen?2:1),x+w,y+h,chosen?TEXT:0xFFDDDDDD);
            if (hover && inverse) g.fill(x+3,y+h-2,x+w-3,y+h-1,WHITE);
            String text=font.plainSubstrByWidth(getMessage().getString(),w-(toggle?27:4));
            g.text(font,text,x+(toggle?1:(w-font.width(text))/2),y+(h-font.lineHeight)/2+(kind==Kind.TAB?0:1),fg,false);
            if (toggle) {
                int tx=x+w-23,ty=y+(h-10)/2;
                g.fill(tx,ty,tx+21,ty+10,chosen?TEXT:0xFFA1A1A1);
                int knob=tx+(chosen?12:2);
                g.fill(knob,ty+2,knob+7,ty+8,WHITE);
            }
        }
    }

    private Action button(int x,int y,int w,int h,String label,Kind kind,BooleanSupplier on,Button.OnPress press,String help) {
        return addRenderableWidget(new Action(x,y,w,h,label,kind,on,press,help));
    }
    private void send(int id) {
        if (minecraft!=null && minecraft.gameMode!=null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);
    }
    private ChessboardBlockEntity board() {
        return minecraft!=null && minecraft.level!=null && minecraft.level.getBlockEntity(menu.boardPos()) instanceof ChessboardBlockEntity b ? b : null;
    }
    private void cancelConfirm() { confirmation=-1; remaining=0; }
    private boolean confirm(int id) {
        if (confirmation==id && remaining>0) { cancelConfirm();return true; }
        confirmation=id;remaining=60;refresh();return false;
    }
    @Override protected void init() {
        String draft=code==null?"":code.getValue();
        super.init();
        var be=board();
        if (be==null) { onClose();return; }
        logic=be.gameLogic();cancelConfirm();copyTicks=0;
        button(279,8,19,17,"关闭",Kind.CLOSE,()->false,b->onClose(),"关闭并归还槽位物品");
        var actions=logic.startActions();
        if (selected>=actions.size()) selected=0;
        int n=actions.size();
        if (n<=3) {
            for (int i=0;i<n;i++) {
                int index=i,x=17+i*161/n,end=17+(i+1)*161/n-3;
                String name=actions.get(i).label();
                button(x,58,end-x,18,name,Kind.TAB,()->selected==index,b->{selected=index;cancelConfirm();},name+" · 选中后再开局");
            }
        } else {
            button(17,58,158,18,actions.get(selected).label(),Kind.TAB,()->true,b->{
                selected=(selected+1)%n;cancelConfirm();b.setMessage(Component.literal(actions.get(selected).label()));
            },"点击切换开局方式");
        }
        start=button(17,80,99,19,"开始新局",Kind.PRIMARY,()->false,b->{
            if (confirm(1)) {send(BoardSkinMenu.BUTTON_START_BASE+selected);onClose();}
        },"重新摆棋并清空历史，需再次确认");
        start.active=n>0;
        button(120,80,55,19,"悔棋",Kind.NORMAL,()->false,b->{cancelConfirm();send(BoardSkinMenu.BUTTON_UNDO);},"撤销上一步");
        code=new EditBox(font,leftPos+22,topPos+122,148,12,Component.literal("棋局码"));
        code.setBordered(false);code.setTextColor(TEXT);code.setMaxLength(ImportBoardPayload.MAX_LENGTH);
        code.setHint(Component.literal("在此粘贴棋局码"));code.setValue(draft);code.setResponder(value->cancelConfirm());
        addRenderableWidget(code);
        copy=button(17,139,77,17,"复制当前局",Kind.NORMAL,()->false,b->{
            var current=board();
            if (current!=null && minecraft!=null) {
                minecraft.keyboardHandler.setClipboard(current.gameLogic().encodePieces(current.pieces()));
                copyTicks=35;cancelConfirm();
            }
        },"复制当前棋局，不覆盖输入框");
        importButton=button(98,139,77,17,"导入",Kind.NORMAL,()->false,b->{
            String value=code.getValue().trim();
            if (!value.isEmpty() && confirm(2) && minecraft!=null && minecraft.getConnection()!=null) {
                minecraft.getConnection().send(new ImportBoardPayload(menu.containerId,value));onClose();
            }
        },"粘贴棋局码，再次确认后导入");
        button(17,161,logic.winToggleable()?77:158,17,"侧面菜单",Kind.SWITCH,()->Config.RIGHT_CLICK_OPENS_MENU.get(),b->{
            Config.RIGHT_CLICK_OPENS_MENU.set(!Config.RIGHT_CLICK_OPENS_MENU.get());Config.CLIENT_SPEC.save();
        },"右键棋盘侧面打开菜单，仅本机");
        if (logic.winToggleable()) button(98,161,77,17,"胜利效果",Kind.SWITCH,menu::winFx,b->send(BoardSkinMenu.BUTTON_WIN),"切换本盘胜利动画");
        reset=button(245,39,47,16,"重置",Kind.LINK,()->false,b->{if (confirm(3)) send(BoardSkinMenu.BUTTON_RESET);},"仅恢复材质，保留棋子模型和棋局");
        if (logic.supportsClassicModel()) {
            button(196,160,46,18,"经典",Kind.NORMAL,menu::classicModel,b->send(BoardSkinMenu.BUTTON_CLASSIC),"原版扁平棋子，保留自定义材质");
            button(246,160,46,18,"新版",Kind.NORMAL,()->!menu.classicModel(),b->send(BoardSkinMenu.BUTTON_MODERN),"立体棋子，保留自定义材质");
        }
        refresh();
    }
    private void refresh() {
        updateLabel(start,confirmation==1?"确认开局？":"开始新局");
        updateLabel(reset,confirmation==3?"确认？":"重置");
        updateLabel(copy,copyTicks>0?"已复制":"复制当前局");
        importButton.active=!code.getValue().isBlank();
        updateLabel(importButton,confirmation==2?"确认导入？":"导入");
    }
    private static void updateLabel(Button button, String label) {
        if (!label.equals(button.getMessage().getString())) button.setMessage(Component.literal(label));
    }
    @Override protected void containerTick() {
        super.containerTick();
        if (remaining>0 && --remaining==0) cancelConfirm();
        if (copyTicks>0) copyTicks--;
        if (start!=null) refresh();
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float dt) {
        super.extractBackground(g,mx,my,dt);
        g.blit(PANEL,leftPos,topPos,leftPos+W,topPos+H,0f,1f,0f,1f);
        for (Slot slot:menu.slots) {
            int x=leftPos+slot.x-2,y=topPos+slot.y-2;
            boolean hover=mx>=x && mx<x+20 && my>=y && my<y+20;
            g.fill(x,y,x+20,y+20,hover?TEXT:0xFFDDDDDD);
            g.fill(x+1,y+1,x+19,y+19,hover?WHITE:0xFFF4F4F4);
        }
        g.fill(leftPos+17,topPos+117,leftPos+175,topPos+136,0xFFF1F1F1);
        g.fill(leftPos+17,topPos+135,leftPos+175,topPos+136,code!=null && code.isFocused()?TEXT:0xFFCECECE);
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g,int mx,int my) {
        if (logic==null) return;
        var be=board();
        String name=be==null?"棋盘":be.getBlockState().getBlock().getName().getString();
        g.text(font,font.plainSubstrByWidth(name,154),33,12,WHITE,false);
        g.text(font,logic.cols()+" × "+logic.rows(),204,12,WHITE,false);
        g.text(font,"开局方式",17,43,TEXT,false);
        g.text(font,"棋局码",17,104,MUTED,false);
        g.text(font,"材质",196,43,TEXT,false);
        int[] shown=menu.shownSlots();
        for (int r=0;r<shown.length;r++) {
            int y=BoardSkinMenu.ROW_Y+r*BoardSkinMenu.ROW_H;
            String label=SkinData.slotLabel(shown[r]);String value=currentSkinName(shown[r]);
            g.text(font,font.plainSubstrByWidth(label,33),196,y+4,TEXT,false);
            g.text(font,font.plainSubstrByWidth(value,37),231,y+4,MUTED,false);
            if (mx>=leftPos+195 && mx<leftPos+270 && my>=topPos+y && my<topPos+y+16)
                g.setTooltipForNextFrame(Component.literal(label+"："+value),mx,my);
        }
        if (logic.supportsClassicModel()) g.text(font,"棋子模型",196,147,TEXT,false);
        else if (shown.length<5) g.text(font,"放入方块即可换肤",196,161,MUTED,false);
        g.text(font,"快捷栏",19,201,MUTED,false);
    }
    private String currentSkinName(int slot) {
        String id=menu.currentSkin(slot);
        if (SkinData.blankToNull(id)==null) return "默认";
        Identifier key=Identifier.tryParse(id);
        Block block=key==null?null:BuiltInRegistries.BLOCK.getValue(key);
        return block==null || block==Blocks.AIR?id:block.getName().getString();
    }
    @Override public boolean isPauseScreen() { return false; }
}
