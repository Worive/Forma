package com.worive.forma.client.ui.workspace;

/** Inverse mappings from destination to source. Clamp at the normalized edges and leave zero settings unchanged. */
enum DeformExample {

    // At maximum shrink the top still has one fifth of its original width.
    TAPER("Taper", "Narrow the top in X and Z, keeping the base fixed",
        "shrink=160; scale=1-shrink*(y+1)/640; x=max(-1,min(1,x/scale)); z=max(-1,min(1,z/scale))"),
    TWIST("Twist", "Rotate around Y from zero at the base to the chosen degrees at the top",
        "degrees=90; a=degrees*pi*(y+1)/360; c=cos(a); s=sin(a); u=x; "
            + "x=max(-1,min(1,u*c+z*s)); z=max(-1,min(1,z*c-u*s))"),
    SHEAR("Shear", "Shift higher layers toward +X, keeping the base fixed", "shift=128; x=max(-1,x-shift*(y+1)/512)"),
    BEND("Bend", "Arch the middle upward, keeping both X ends fixed", "rise=128; y=max(-1,y-rise*(1-x^2)/256)");

    final String label;
    final String help;
    final String source;

    DeformExample(String label, String help, String source) {
        this.label = label;
        this.help = help;
        this.source = source;
    }
}
