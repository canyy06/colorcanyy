//! The app draws the point curves itself, with a Kotlin port of the engine's spline (`Spline` in `ToneCurve.kt`).

use lightcraft_color::spline::MonotoneCurve;

/// The same points and values as in `CurveTest.kt`. When this fails the engine draws its curves another way: change the port, then
/// the values in both tests.
#[test]
fn the_app_draws_the_curve_of_the_engine() {
    const AT: [f64; 9] = [0.0, 0.1, 0.25, 0.305, 0.5, 0.62, 0.8, 0.97, 1.0];
    let straight = [0.0, 0.1, 0.25, 0.305, 0.5, 0.62, 0.8, 0.97, 1.0];
    let curves: [(&[(f64, f64)], [f64; 9]); 8] = [
        (&[], straight),
        (&[(0.4, 0.9)], straight),
        (&[(0.0, 0.1), (1.0, 0.8)], [0.1, 0.17, 0.275, 0.3135, 0.45, 0.534, 0.66, 0.779, 0.8]),
        (
            &[(0.0, 0.0), (64.0 / 255.0, 40.0 / 255.0), (190.0 / 255.0, 220.0 / 255.0), (1.0, 1.0)],
            [
                0.0,
                0.05286979675292969,
                0.15585916382925852,
                0.2191565801713934,
                0.5156924768152072,
                0.7055830086048462,
                0.9073500227583068,
                0.9852326000715261,
                1.0,
            ],
        ),
        (
            &[(0.0, 0.0), (0.3, 0.02), (0.31, 0.95), (1.0, 1.0)],
            [
                0.0,
                0.0007534800866735676,
                0.01157607101101716,
                0.48497826094244295,
                0.9809617861025856,
                0.9916223369347129,
                0.9987482239976315,
                0.9999865987705983,
                1.0,
            ],
        ),
        (&[(0.0, 1.0), (0.25, 0.2), (0.5, 0.7), (0.75, 0.7), (1.0, 0.0)], [1.0, 0.6032, 0.2, 0.261952, 0.7, 0.7, 0.6496, 0.0928704, 0.0]),
        (
            &[(0.2, 0.3), (0.6, 0.35), (0.9, 0.9)],
            [0.3, 0.3, 0.3019320255841539, 0.30367774694483773, 0.3221539397902481, 0.36120666448600436, 0.6841921740892913, 0.9, 0.9],
        ),
        // out of order, and two at the same place
        (&[(1.0, 0.9), (0.5, 0.6), (0.5, 0.2), (0.0, 0.05)], [0.05, 0.164, 0.340625, 0.403639875, 0.6, 0.689328, 0.792, 0.882423, 0.9]),
    ];
    for (points, values) in curves {
        let curve = MonotoneCurve::new(points);
        for (x, value) in AT.into_iter().zip(values) {
            assert!((curve.eval(x) - value).abs() < 1e-12, "{points:?} at {x}: {} instead of {value}", curve.eval(x));
        }
    }
}
