package app.hiro.copysms;

import a7.d0;

/** Local, per-detection settings for the actions that follow a suspended Room write. */
public final class WorkerSettings {
    private WorkerSettings() {}

    public static d0 remaining(d0 first, d0 current) {
        if (first == current) return current;
        d0 effects = new d0();
        d0.F(effects, current.O()); // auto-copy
        d0.C(effects, first.T() && current.T()); // opt-out of sensitive flag
        d0.I(effects, first.Y() && current.Y()); // copy confirmation
        d0.x(effects, first.Z() && current.Z()); // code in toast
        d0.H(effects, first.W() && current.W()); // app notification
        if (first.R() && current.R() && first.J().equals(current.J())) {
            d0.E(effects, true);
            d0.G(effects, first.J());
        }
        return effects;
    }
}
