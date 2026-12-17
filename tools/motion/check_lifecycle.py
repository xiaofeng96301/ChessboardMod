"""Compile the production tracker against small world/sound fixtures. No game or Gradle needed."""
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

here = Path(__file__).resolve().parent
base = here.parents[1] / 'src/main/java/com/chessboard'
renderer = base / 'client/renderer'
with TemporaryDirectory(dir=here) as work:
    out = Path(work)
    def stub(name, body):
        pkg, _, cls = name.rpartition('.')
        (out / (cls + '.java')).write_text(f'package {pkg}; public {body}', encoding='utf-8')

    core = 'net.minecraft.core.'
    block = 'net.minecraft.world.level.block.'
    state = block + 'state.BlockState'
    mod = 'com.chessboard.'
    client = mod + 'client.renderer.'
    stub(core+'BlockPos', 'record BlockPos(int getX, int getY, int getZ) {}')
    stub(core+'SectionPos', 'class SectionPos { public static int blockToSectionCoord(int x){return x>>4;} }')
    stub(core+'Direction', 'enum Direction { SOUTH }')
    stub('net.minecraft.sounds.SoundEvent','class SoundEvent {}')
    stub('net.minecraft.sounds.SoundSource','enum SoundSource { BLOCKS }')
    stub(block+'SoundType','''class SoundType {
        public net.minecraft.sounds.SoundEvent getPlaceSound(){return null;}
        public float getVolume(){return 1;} public float getPitch(){return 1;}
    }''')
    stub(state,'''class BlockState {
        public net.minecraft.core.Direction getValue(Object o){return net.minecraft.core.Direction.SOUTH;}
        public net.minecraft.world.level.block.SoundType getSoundType(){return new net.minecraft.world.level.block.SoundType();}
        public BlockState defaultBlockState(){return this;}
    }''')
    stub(block+'Blocks',f'class Blocks {{ public static final {state} STRIPPED_OAK_LOG = new {state}(); }}')
    stub('net.minecraft.world.level.Level','''class Level {
        public Object board; public int sounds;
        public Object getBlockEntity(net.minecraft.core.BlockPos p){return board;}
        public boolean isClientSide(){return true;}
        public void playLocalSound(Object... args){sounds++;}
        public void setSectionDirtyWithNeighbors(int x,int y,int z){}
    }''')
    stub('net.minecraft.client.Minecraft','''class Minecraft {
        private static final Minecraft INSTANCE=new Minecraft();
        public static Minecraft getInstance(){return INSTANCE;}
        public net.minecraft.world.level.Level level;
    }''')
    stub('net.neoforged.bus.api.SubscribeEvent','@interface SubscribeEvent {}')
    stub('net.neoforged.neoforge.client.event.ClientTickEvent','class ClientTickEvent { public static class Post {} }')
    stub(mod+'SkinData','''class SkinData {
        public static int slotFor(Object logic,int p){return -1;}
        public static net.minecraft.world.level.block.state.BlockState stateOf(String id){return null;}
    }''')
    stub(mod+'block.ChessboardBlock','class ChessboardBlock {public static final Object FACING=new Object();}')
    stub(client+'ChessboardPieceGeometry','''class ChessboardPieceGeometry {
        static void gridPos(Object g,Object facing,int row,int col,float[] out){out[0]=col;out[1]=row;}
        static float stackLift(Object g,int i){return 0;}
    }''')
    stub(mod+'blockentity.ChessboardBlockEntity','''class ChessboardBlockEntity {
        public int[] pieces = new int[64]; public int seq;
        public net.minecraft.core.BlockPos getBlockPos(){return new net.minecraft.core.BlockPos(0,0,0);}
        public net.minecraft.world.level.block.state.BlockState getBlockState(){return new net.minecraft.world.level.block.state.BlockState();}
        public com.chessboard.api.BoardGameLogic gameLogic(){return com.chessboard.game.ChessLogic.INSTANCE;}
        public int[] pieces(){return pieces;} public int selRow(){return -1;} public int selCol(){return -1;}
        public int selIdx(){return 0;} public boolean winFx(){return false;} public String[] skins(){return new String[13];}
        public int from=0, to=1; public int motionSeq(){return seq;} public int motionFrom(){return from;} public int motionTo(){return to;}
        public int motionPiece(){return 5;}
    }''')
    files = [*out.glob('*.java'), *base.glob('api/*.java'), base/'api/skin/SkinSlots.java',base/'game/ChessLogic.java',
             here/'TrackerLifecycleTest.java', *[renderer/(name+'.java') for name in
             ('ChessboardAnimTracker','PieceMotion','PieceTracks','MotionSignal','RenderCells')]]
    subprocess.run(['javac','-encoding','UTF-8','-cp',out,'-d',out,*files],check=True)
    subprocess.run(['java','-cp',out,client+'TrackerLifecycleTest'],check=True)
