"""Mesh helpers for laminated windows, inset panels, indicator lights and ribs."""

from itertools import pairwise
from math import cos, sin, tau

from hcmt.mesh import X, Y, add, cross, point, rounded, scale, unit


def circle(m, tile, centre, radius, right=X, up=Y, n=18):
    angles = [(cos(tau * i / n), sin(tau * i / n)) for i in range(n)]
    m.face(
        tile,
        [point(centre, right, u * radius, up, v * radius) for u, v in angles],
        [(0.5 + u * 0.5, 0.5 + v * 0.5) for u, v in angles],
    )


def aperture(
    m,
    c,
    frame,
    rect,
    span,
    radius,
    outer,
    inner,
    *,
    outer_group="shell",
    inner_group="lining",
    glass_group="glass",
    pane="outside",
    inside="inside",
    rail="windowrubber",
    rim="frame",
    depth=0.135,
    reveal=0.024,
    uv=None,
    uv_inner=None,
    steps=3,
    bead=0.039,
):
    """Build an opening through a rectangular wall, never put a window on top of a solid wall.

    frame(u, v, offset) maps to the car; U goes right for an outside observer, V goes up.
    The outer edge of the gasket is the specified rounded opening. The two halves of
    the return share the same lip, with different tint on each side of the glass.
    """
    l, b, r, t = rect
    width, height = span
    assert l <= -width / 2 + 1e-6 and r >= width / 2 - 1e-6 and b <= -height / 2 + 1e-6 and t >= height / 2 - 1e-6, (
        rect,
        span,
    )
    corners = [(u, v) for u, v in ((r, t), (l, t), (l, b), (r, b)) for _ in range(steps + 1)]

    def profile(inset):
        return rounded(width - 2 * inset, height - 2 * inset, max(0.006, radius - inset), steps)

    def join(tile, o, i, back=False, projection=None):
        aa, d1 = o
        bb, d2 = i
        for j in range(len(aa)):
            points = [aa[j - 1], aa[j], bb[j], bb[j - 1]]
            coords = [frame(u, v, d) for (u, v), d in zip(points, (d1, d1, d2, d2))]
            uvp = [projection(u, v) for u, v in points] if projection else None
            m.face(tile, coords, uvp, reverse=back)

    lip = profile(bead)
    old = m.group
    m.group = outer_group
    join(outer, (corners, 0), (profile(0), 0), projection=uv)
    join(c[rim], (profile(0), 0), (profile(bead * 0.5), 0.009))
    join(c[rail], (profile(bead * 0.5), 0.009), (lip, -reveal))
    m.group = inner_group
    join(inner, (corners, -depth), (profile(-0.007), -depth), True, uv_inner)
    join(c["lip"], (profile(-0.007), -depth), (profile(0.011), -0.8 * depth), True)
    join(c["shell"], (profile(0.011), -0.8 * depth), (profile(0.022), -reveal - 0.012), True)
    join(c[rail], (profile(0.022), -reveal - 0.012), (lip, -reveal), True)
    m.group = glass_group
    p = [frame(u, v, -reveal) for u, v in lip]
    coords = [(u / (width - 2 * bead) + 0.5, v / (height - 2 * bead) + 0.5) for u, v in lip]
    m.face(c["glass_" + pane], p, coords)
    m.face(c["glass_" + inside], p, coords, reverse=True)
    m.group = old


def bevel(m, c, centre, width, height, depth, tile, right=X, up=Y, edge="black", inset=0.014, r=0.025):
    """A printed face with a chamfered surround facing the viewer."""
    axis = cross(right, up)
    m.box(c[edge], add(centre, scale(axis, -depth / 2)), (width, height, depth), r, 2, right=right, up=up)
    m.panel(
        c[tile],
        add(centre, scale(axis, 0.0015)),
        width - inset * 2,
        height - inset * 2,
        right=right,
        up=up,
        r=max(0.001, r - inset),
        steps=2,
    )


def lathe(m, tile, centre, section, axis=X, up=Y, sides=24):
    """Surface of revolution. Section goes from the axis at the negative end to the positive end."""
    radii = [add(scale(up, cos(i * tau / sides)), scale(cross(axis, up), sin(i * tau / sides))) for i in range(sides)]
    for (u, r), (v, s) in pairwise(section):
        for j, normal in enumerate(radii):
            a, b = radii[j - 1], normal
            verts = [
                point(centre, axis, offset, rad, h) for offset, rad, h in [(u, a, r), (u, b, r), (v, b, s), (v, a, s)]
            ]
            norms = [unit(add(scale(axis, r - s), scale(n, v - u))) for n in (a, b, b, a)]
            m.face(tile, verts, normals=norms)


def handrail(m, tile, path, r=0.016, n=6):
    m.pipe(tile, path, r, n, False)


def edge(m, tile, centre, right, up, w, h, r=0.06, t=0.009):
    loop = [point(centre, right, x, up, y) for x, y in rounded(w, h, r, 2)]
    m.pipe(tile, loop + loop[:1], t, 5, False)
