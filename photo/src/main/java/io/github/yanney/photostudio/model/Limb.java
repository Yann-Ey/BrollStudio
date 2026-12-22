package io.github.yanney.photostudio.model;

/** Ce qu'on ajoute à un membre par-dessus son animation : rotation en degrés, décalage en pixels, taille. */
public final class Limb {
    public float rx, ry, rz;
    public float px, py, pz;
    public float scale = 1;
    public boolean hidden;

    public Limb() {}

    public Limb(double rx, double ry, double rz) {
        this.rx = (float) rx;
        this.ry = (float) ry;
        this.rz = (float) rz;
    }

    public boolean neutral() {
        return rx == 0 && ry == 0 && rz == 0 && px == 0 && py == 0 && pz == 0 && scale == 1 && !hidden;
    }

    public Limb copy() {
        Limb c = mirrored();
        c.ry = ry;
        c.rz = rz;
        c.px = px;
        return c;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Limb l && rx == l.rx && ry == l.ry && rz == l.rz && px == l.px && py == l.py && pz == l.pz && scale == l.scale && hidden == l.hidden;
    }

    @Override
    public int hashCode() {
        return Float.hashCode(rx) * 31 + Float.hashCode(ry) * 17 + Float.hashCode(rz);
    }

    public Limb mirrored() {
        Limb m = new Limb(rx, -ry, -rz);
        m.px = -px;
        m.py = py;
        m.pz = pz;
        m.scale = scale;
        m.hidden = hidden;
        return m;
    }
}
