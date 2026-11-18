package com.touchless.studio.soundcraftf6220f;

/**
 * Electric, high-contrast DAW colors. Stored in ARGB so colors survive JSON save,
 * Undo/Redo and do not depend on Android theme resources.
 */
public final class TrackPalette {
    private TrackPalette(){}
    public static final String[] LABELS={
        "Neon Cyan","Electric Violet","Laser Blue","Solar Orange",
        "Hot Pink","Acid Lime","Aqua Mint","Magenta"
    };
    public static final int[] COLORS={
        0xFF00F0FF,0xFFB45BFF,0xFF398EFF,0xFFFF9A22,
        0xFFFF50AA,0xFFB1F748,0xFF38FFD5,0xFFFF5EEA
    };
    public static int colorFor(ProjectModel.Track track){
        if(track==null)return COLORS[0];
        return track.color==0?COLORS[Math.floorMod(track.id-1,COLORS.length)]:track.color;
    }
    public static int indexOf(int color){
        for(int i=0;i<COLORS.length;i++)if(COLORS[i]==color)return i;
        return -1;
    }
}