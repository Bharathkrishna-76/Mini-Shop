#!/usr/bin/env python3
"""
BillPulse Client Presentation Generator
Produces:
  1. BillPulse_Client_Overview.pdf (10-page 16:9 widescreen vector PDF with
     PDF Shading gradients, embedded JPEG artwork, flowcharts, architecture,
     phone UI designs, color system, uses & benefits, motion storyboard, and
     PDF presentation page transition animations /Trans)
  2. BillPulse_Client_Overview_Animated.html (self-contained interactive
     HTML5/SVG animated client pitch deck)
"""

import base64
import math
import os
import struct
import zlib

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
PDF_OUT = os.path.join(ROOT, "BillPulse_Client_Overview.pdf")
HTML_OUT = os.path.join(ROOT, "BillPulse_Client_Overview_Animated.html")

IMG_ICON = os.path.join(ROOT, "app/src/main/res/drawable/img_app_icon_fg.jpg")
IMG_HERO = os.path.join(ROOT, "app/src/main/res/drawable/img_hero_commerce_banner.jpg")
IMG_SHOP = os.path.join(ROOT, "app/src/main/res/drawable/img_shop_storefront_art.jpg")

# Slide dimensions (16:9 widescreen: 960 x 540 pt)
W, H = 960.0, 540.0

# Authentic BillPulse Brand Colors (normalized RGB)
def hx(code):
    code = code.lstrip("#")
    return (int(code[0:2], 16) / 255.0, int(code[2:4], 16) / 255.0, int(code[4:6], 16) / 255.0)

INDIGO = hx("#4338CA")
INDIGO_DARK = hx("#1E1B4B")
INDIGO_MID = hx("#312E81")
INDIGO_LIGHT = hx("#E0E7FF")
INDIGO_SOFT = hx("#EEF2FF")

PURPLE = hx("#7C3AED")
PURPLE_LIGHT = hx("#EDE9FE")

EMERALD = hx("#10B981")
EMERALD_DARK = hx("#059669")
EMERALD_DEEP = hx("#064E3B")
EMERALD_LIGHT = hx("#D1FAE5")

CYAN = hx("#06B6D4")
CYAN_LIGHT = hx("#CFFAFE")

AMBER = hx("#F59E0B")
AMBER_DARK = hx("#D97706")
AMBER_LIGHT = hx("#FEF3C7")

ROSE = hx("#E11D48")
ROSE_LIGHT = hx("#FFE4E6")

SLATE_950 = hx("#0B1120")
SLATE_900 = hx("#0F172A")
SLATE_800 = hx("#1E293B")
SLATE_600 = hx("#475569")
SLATE_500 = hx("#64748B")
SLATE_300 = hx("#CBD5E1")
SLATE_200 = hx("#E2E8F0")
SLATE_100 = hx("#F1F5F9")
BG_LIGHT = hx("#F4F6FB")
WHITE = (1.0, 1.0, 1.0)


def pdf_escape(text):
    """Sanitize and escape text for PDF Type1 WinAnsi encoding."""
    replacements = {
        "\u2014": "-",
        "\u2013": "-",
        "\u2022": "-",
        "\u2018": "'",
        "\u2019": "'",
        "\u201c": '"',
        "\u201d": '"',
        "\u20b9": "Rs.",
        "\u2192": "->",
        "\u2212": "-",
        "\u00d7": "x",
    }
    for k, v in replacements.items():
        text = text.replace(k, v)
    out = []
    for ch in text:
        if 32 <= ord(ch) <= 126:
            if ch in ("\\", "(", ")"):
                out.append("\\" + ch)
            else:
                out.append(ch)
        else:
            out.append(" ")
    return "".join(out)


def char_width(ch, bold=False):
    if ch in "ilIjtf.,:;!'|[]() ":
        return 0.28
    if ch in "mwMW@%":
        return 0.84
    if ch.isupper():
        return 0.67 if bold else 0.64
    if ch.isdigit():
        return 0.56
    return 0.52 if bold else 0.49


def text_width(text, size, bold=False):
    return sum(char_width(c, bold) for c in text) * size


def wrap_text(text, max_w, size, bold=False):
    words = text.split()
    lines = []
    cur = ""
    for w in words:
        cand = (cur + " " + w).strip()
        if text_width(cand, size, bold) <= max_w or not cur:
            cur = cand
        else:
            lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    return lines


def read_jpeg_info(path):
    data = open(path, "rb").read()
    i = 2
    while i < len(data):
        marker = data[i:i + 2]
        if marker in (b"\xff\xc0", b"\xff\xc1", b"\xff\xc2"):
            h, w = struct.unpack(">HH", data[i + 5:i + 9])
            return data, w, h
        length = struct.unpack(">H", data[i + 2:i + 4])[0]
        i += 2 + length
    raise ValueError(f"Could not parse JPEG dimensions for {path}")


class SlideCanvas:
    """High-level vector graphics canvas using top-left coordinates (x, y from top)."""

    def __init__(self, width=W, height=H, transition=None):
        self.w = width
        self.h = height
        self.ops = []
        self.shadings = {}
        self.extgstates = {}
        self.images_used = set()
        self.transition = transition or ("Dissolve", 0.7)

    def _y(self, y):
        return self.h - y

    def _alpha_gs(self, fill_a=1.0, stroke_a=1.0):
        key = f"GS_{int(round(fill_a * 100))}_{int(round(stroke_a * 100))}"
        if key not in self.extgstates:
            self.extgstates[key] = (fill_a, stroke_a)
        return key

    def save(self):
        self.ops.append("q")

    def restore(self):
        self.ops.append("Q")

    def set_alpha(self, fill_a=1.0, stroke_a=None):
        if stroke_a is None:
            stroke_a = fill_a
        gs = self._alpha_gs(fill_a, stroke_a)
        self.ops.append(f"/{gs} gs")

    def rect(self, x, y, w, h, fill=None, stroke=None, lw=1.0, alpha=1.0):
        py = self._y(y + h)
        self.save()
        if alpha < 1.0:
            self.set_alpha(alpha)
        if fill is not None:
            self.ops.append(f"{fill[0]:.3f} {fill[1]:.3f} {fill[2]:.3f} rg")
        if stroke is not None:
            self.ops.append(f"{lw:.2f} w {stroke[0]:.3f} {stroke[1]:.3f} {stroke[2]:.3f} RG")
        self.ops.append(f"{x:.2f} {py:.2f} {w:.2f} {h:.2f} re")
        if fill is not None and stroke is not None:
            self.ops.append("B")
        elif fill is not None:
            self.ops.append("f")
        elif stroke is not None:
            self.ops.append("S")
        self.restore()

    def _round_rect_path(self, x, y, w, h, r):
        r = min(r, w / 2.0, h / 2.0)
        k = 0.55228475 * r
        x0, x1 = x, x + w
        y0, y1 = self._y(y + h), self._y(y)  # bottom, top in PDF coords
        cmds = [
            f"{x0 + r:.2f} {y0:.2f} m",
            f"{x1 - r:.2f} {y0:.2f} l",
            f"{x1 - r + k:.2f} {y0:.2f} {x1:.2f} {y0 + r - k:.2f} {x1:.2f} {y0 + r:.2f} c",
            f"{x1:.2f} {y1 - r:.2f} l",
            f"{x1:.2f} {y1 - r + k:.2f} {x1 - r + k:.2f} {y1:.2f} {x1 - r:.2f} {y1:.2f} c",
            f"{x0 + r:.2f} {y1:.2f} l",
            f"{x0 + r - k:.2f} {y1:.2f} {x0:.2f} {y1 - r + k:.2f} {x0:.2f} {y1 - r:.2f} c",
            f"{x0:.2f} {y0 + r:.2f} l",
            f"{x0:.2f} {y0 + r - k:.2f} {x0 + r - k:.2f} {y0:.2f} {x0 + r:.2f} {y0:.2f} c",
            "h",
        ]
        return "\n".join(cmds)

    def round_rect(self, x, y, w, h, r=10.0, fill=None, stroke=None, lw=1.0, alpha=1.0, shadow=False):
        if shadow:
            self.round_rect(x + 2, y + 3, w, h, r=r, fill=SLATE_900, alpha=0.07)
        self.save()
        if alpha < 1.0:
            self.set_alpha(alpha)
        if fill is not None:
            self.ops.append(f"{fill[0]:.3f} {fill[1]:.3f} {fill[2]:.3f} rg")
        if stroke is not None:
            self.ops.append(f"{lw:.2f} w {stroke[0]:.3f} {stroke[1]:.3f} {stroke[2]:.3f} RG")
        self.ops.append(self._round_rect_path(x, y, w, h, r))
        if fill is not None and stroke is not None:
            self.ops.append("B")
        elif fill is not None:
            self.ops.append("f")
        elif stroke is not None:
            self.ops.append("S")
        self.restore()

    def gradient_round_rect(self, x, y, w, h, c1, c2, r=0.0, angle="horizontal", alpha=1.0):
        sh_name = f"SH_{len(self.shadings) + 1}"
        x0, x1 = x, x + w
        y0, y1 = self._y(y + h), self._y(y)
        if angle == "horizontal":
            coords = (x0, y0, x1, y0)
        elif angle == "vertical":
            coords = (x0, y1, x0, y0)
        else:  # diagonal
            coords = (x0, y1, x1, y0)
        self.shadings[sh_name] = (coords, c1, c2)
        self.save()
        if alpha < 1.0:
            self.set_alpha(alpha)
        if r > 0:
            self.ops.append(self._round_rect_path(x, y, w, h, r))
        else:
            self.ops.append(f"{x0:.2f} {y0:.2f} {w:.2f} {h:.2f} re")
        self.ops.append("W n")
        self.ops.append(f"/{sh_name} sh")
        self.restore()

    def circle(self, cx, cy, radius, fill=None, stroke=None, lw=1.0, alpha=1.0):
        py = self._y(cy)
        k = 0.55228475 * radius
        self.save()
        if alpha < 1.0:
            self.set_alpha(alpha)
        if fill is not None:
            self.ops.append(f"{fill[0]:.3f} {fill[1]:.3f} {fill[2]:.3f} rg")
        if stroke is not None:
            self.ops.append(f"{lw:.2f} w {stroke[0]:.3f} {stroke[1]:.3f} {stroke[2]:.3f} RG")
        self.ops.append(
            f"{cx + radius:.2f} {py:.2f} m "
            f"{cx + radius:.2f} {py + k:.2f} {cx + k:.2f} {py + radius:.2f} {cx:.2f} {py + radius:.2f} c "
            f"{cx - k:.2f} {py + radius:.2f} {cx - radius:.2f} {py + k:.2f} {cx - radius:.2f} {py:.2f} c "
            f"{cx - radius:.2f} {py - k:.2f} {cx - k:.2f} {py - radius:.2f} {cx:.2f} {py - radius:.2f} c "
            f"{cx + k:.2f} {py - radius:.2f} {cx + radius:.2f} {py - k:.2f} {cx + radius:.2f} {py:.2f} c h"
        )
        if fill is not None and stroke is not None:
            self.ops.append("B")
        elif fill is not None:
            self.ops.append("f")
        elif stroke is not None:
            self.ops.append("S")
        self.restore()

    def diamond(self, cx, cy, rx, ry, fill=None, stroke=None, lw=1.5):
        py = self._y(cy)
        self.save()
        if fill is not None:
            self.ops.append(f"{fill[0]:.3f} {fill[1]:.3f} {fill[2]:.3f} rg")
        if stroke is not None:
            self.ops.append(f"{lw:.2f} w {stroke[0]:.3f} {stroke[1]:.3f} {stroke[2]:.3f} RG")
        self.ops.append(
            f"{cx:.2f} {py + ry:.2f} m {cx + rx:.2f} {py:.2f} l "
            f"{cx:.2f} {py - ry:.2f} l {cx - rx:.2f} {py:.2f} l h"
        )
        if fill is not None and stroke is not None:
            self.ops.append("B")
        elif fill is not None:
            self.ops.append("f")
        elif stroke is not None:
            self.ops.append("S")
        self.restore()

    def line(self, x1, y1, x2, y2, color=SLATE_300, lw=1.2, dashed=False, alpha=1.0):
        self.save()
        if alpha < 1.0:
            self.set_alpha(alpha)
        if dashed:
            self.ops.append("[4 3] 0 d")
        self.ops.append(f"{lw:.2f} w 1 J {color[0]:.3f} {color[1]:.3f} {color[2]:.3f} RG")
        self.ops.append(f"{x1:.2f} {self._y(y1):.2f} m {x2:.2f} {self._y(y2):.2f} l S")
        self.restore()

    def arrow(self, x1, y1, x2, y2, color=INDIGO, lw=1.6, head=6.5, dashed=False):
        self.line(x1, y1, x2, y2, color=color, lw=lw, dashed=dashed)
        ang = math.atan2(y2 - y1, x2 - x1)
        a1 = ang + math.radians(150)
        a2 = ang - math.radians(150)
        p1x, p1y = x2 + head * math.cos(a1), y2 + head * math.sin(a1)
        p2x, p2y = x2 + head * math.cos(a2), y2 + head * math.sin(a2)
        self.save()
        self.ops.append(f"{color[0]:.3f} {color[1]:.3f} {color[2]:.3f} rg")
        self.ops.append(
            f"{x2:.2f} {self._y(y2):.2f} m {p1x:.2f} {self._y(p1y):.2f} l "
            f"{p2x:.2f} {self._y(p2y):.2f} l h f"
        )
        self.restore()

    def polyline(self, pts, color=INDIGO, lw=2.0, fill_area_bottom_y=None, fill_color=None, fill_alpha=0.18):
        if len(pts) < 2:
            return
        if fill_area_bottom_y is not None and fill_color is not None:
            self.save()
            self.set_alpha(fill_alpha)
            self.ops.append(f"{fill_color[0]:.3f} {fill_color[1]:.3f} {fill_color[2]:.3f} rg")
            cmd = [f"{pts[0][0]:.2f} {self._y(fill_area_bottom_y):.2f} m"]
            for px, py in pts:
                cmd.append(f"{px:.2f} {self._y(py):.2f} l")
            cmd.append(f"{pts[-1][0]:.2f} {self._y(fill_area_bottom_y):.2f} l h f")
            self.ops.append(" ".join(cmd))
            self.restore()
        self.save()
        self.ops.append(f"{lw:.2f} w 1 J 1 j {color[0]:.3f} {color[1]:.3f} {color[2]:.3f} RG")
        cmd = [f"{pts[0][0]:.2f} {self._y(pts[0][1]):.2f} m"]
        for px, py in pts[1:]:
            cmd.append(f"{px:.2f} {self._y(py):.2f} l")
        cmd.append("S")
        self.ops.append(" ".join(cmd))
        self.restore()

    def donut_chart(self, cx, cy, outer_r, inner_r, slices):
        """slices: list of (fraction, color)"""
        start_deg = -90.0
        for frac, col in slices:
            if frac <= 0:
                continue
            sweep = frac * 360.0
            steps = max(8, int(sweep / 6))
            self.save()
            self.ops.append(f"{col[0]:.3f} {col[1]:.3f} {col[2]:.3f} rg")
            pts = []
            for i in range(steps + 1):
                a = math.radians(start_deg + sweep * i / steps)
                pts.append((cx + outer_r * math.cos(a), cy + outer_r * math.sin(a)))
            for i in range(steps, -1, -1):
                a = math.radians(start_deg + sweep * i / steps)
                pts.append((cx + inner_r * math.cos(a), cy + inner_r * math.sin(a)))
            cmd = [f"{pts[0][0]:.2f} {self._y(pts[0][1]):.2f} m"]
            for px, py in pts[1:]:
                cmd.append(f"{px:.2f} {self._y(py):.2f} l")
            cmd.append("h f")
            self.ops.append(" ".join(cmd))
            self.restore()
            start_deg += sweep

    def image(self, name, x, y, w, h, clip_r=0.0):
        self.images_used.add(name)
        py = self._y(y + h)
        self.save()
        if clip_r > 0:
            self.ops.append(self._round_rect_path(x, y, w, h, clip_r))
            self.ops.append("W n")
        self.ops.append(f"{w:.2f} 0 0 {h:.2f} {x:.2f} {py:.2f} cm /{name} Do")
        self.restore()

    def text(self, x, y, s, size=11, color=SLATE_900, bold=False, mono=False, align="left", alpha=1.0):
        font = "/F3" if mono else ("/F2" if bold else "/F1")
        tw = text_width(s, size, bold)
        tx = x
        if align == "center":
            tx = x - tw / 2.0
        elif align == "right":
            tx = x - tw
        # y is top-ish baseline offset for intuitive placement
        py = self._y(y + size * 0.82)
        self.save()
        if alpha < 1.0:
            self.set_alpha(alpha)
        self.ops.append(f"BT {font} {size:.1f} Tf {color[0]:.3f} {color[1]:.3f} {color[2]:.3f} rg {tx:.2f} {py:.2f} Td ({pdf_escape(s)}) Tj ET")
        self.restore()

    def text_block(self, x, y, s, max_w, size=10.5, line_h=14.5, color=SLATE_600, bold=False, align="left"):
        lines = wrap_text(s, max_w, size, bold)
        cy = y
        for line in lines:
            self.text(x, cy, line, size=size, color=color, bold=bold, align=align)
            cy += line_h
        return cy

    def pill(self, x, y, label, bg=INDIGO_LIGHT, fg=INDIGO, size=8.5, pad_x=9.0, h=18.0, align="left"):
        tw = text_width(label, size, bold=True)
        w = tw + pad_x * 2
        px = x if align == "left" else (x - w / 2.0 if align == "center" else x - w)
        self.round_rect(px, y, w, h, r=h / 2.0, fill=bg)
        self.text(px + w / 2.0, y + (h - size) / 2.0 - 0.5, label, size=size, color=fg, bold=True, align="center")
        return w


def draw_chrome(c, page_num, total_pages, badge, title, subtitle, accent1=INDIGO, accent2=EMERALD):
    """Consistent bright modern light-canvas slide header & footer."""
    c.rect(0, 0, W, H, fill=BG_LIGHT)
    # Top vibrant gradient header strip
    c.gradient_round_rect(0, 0, W, 74, accent1, accent2, r=0, angle="horizontal")
    # Decorative subtle translucent orbs in header
    c.circle(W - 45, 22, 55, fill=WHITE, alpha=0.09)
    c.circle(W - 130, 62, 34, fill=WHITE, alpha=0.07)

    c.pill(32, 14, badge, bg=WHITE, fg=accent1, size=8.0, pad_x=8.5, h=16.5)
    c.text(32, 34, title, size=19, color=WHITE, bold=True)
    c.text(32, 55, subtitle, size=9.8, color=WHITE, alpha=0.90)

    # Right header mini app brand badge
    c.round_rect(W - 142, 18, 110, 38, r=10, fill=WHITE, alpha=0.16)
    c.image("IM_ICON", W - 136, 23, 28, 28, clip_r=7)
    c.text(W - 102, 24, "BillPulse", size=11.5, color=WHITE, bold=True)
    c.text(W - 102, 39, "Client Deck", size=8.0, color=WHITE, alpha=0.88)

    # Bottom sleek footer bar
    c.line(32, H - 26, W - 32, H - 26, color=SLATE_200, lw=0.8)
    c.text(32, H - 19, "BillPulse  |  Multi-Shop Retail Sales, Billing & Analytics Platform", size=8.0, color=SLATE_500)
    c.text(W - 32, H - 19, f"Page {page_num:02d} of {total_pages:02d}", size=8.0, color=SLATE_600, bold=True, align="right")


# ==============================================================================
# SLIDE 1: HERO COVER SLIDE
# ==============================================================================
def build_slide_1():
    c = SlideCanvas(transition=("Dissolve", 0.9))
    # Deep Indigo to Purple/Emerald hero gradient background
    c.gradient_round_rect(0, 0, W, H, INDIGO_DARK, INDIGO, r=0, angle="diagonal")
    c.circle(820, 90, 220, fill=CYAN, alpha=0.14)
    c.circle(120, 480, 190, fill=EMERALD, alpha=0.14)
    c.circle(520, 40, 140, fill=PURPLE, alpha=0.16)

    # Left hero content
    c.round_rect(44, 42, 62, 62, r=16, fill=WHITE, alpha=0.16, stroke=WHITE, lw=0.8)
    c.image("IM_ICON", 49, 47, 52, 52, clip_r=12)
    c.pill(120, 52, "ENTERPRISE CLIENT OVERVIEW  -  ANDROID APP", bg=EMERALD, fg=WHITE, size=8.5, pad_x=11, h=20)
    c.text(120, 78, "BillPulse Retail Suite", size=12, color=INDIGO_LIGHT, bold=True)

    c.text(44, 134, "Smart Multi-Shop", size=34, color=WHITE, bold=True)
    c.text(44, 174, "Billing & Analytics", size=34, color=EMERALD_LIGHT, bold=True)
    c.text(44, 214, "Built for Modern Retail", size=24, color=WHITE, bold=True)

    c.text_block(
        44, 256,
        "A complete native Android billing, branch management, staff verification, "
        "and real-time analytics platform. Designed with offline-first Cloud Firestore "
        "sync, zero-trust role security, and rich visual dashboards.",
        max_w=425, size=11.0, line_h=16.5, color=INDIGO_LIGHT
    )

    # Capability pills row
    px = 44
    for label, col in [
        ("Kotlin + Jetpack Compose", PURPLE),
        ("Offline-First Firestore", EMERALD_DARK),
        ("Zero-Trust RBAC", CYAN),
    ]:
        w = c.pill(px, 342, label, bg=col, fg=WHITE, size=8.5, pad_x=10, h=22)
        px += w + 8

    # Right floating showcase card with real hero artwork + live KPI overlay
    c.round_rect(496, 54, 420, 318, r=20, fill=WHITE, alpha=0.12, stroke=WHITE, lw=1.0)
    c.image("IM_HERO", 510, 68, 392, 218, clip_r=14)
    # Floating metric badges below artwork
    c.round_rect(510, 298, 188, 60, r=12, fill=SLATE_950, alpha=0.58)
    c.text(524, 308, "LIVE ARCHITECTURE", size=7.8, color=CYAN_LIGHT, bold=True)
    c.text(524, 323, "Admin + Worker Portals", size=11.5, color=WHITE, bold=True)
    c.text(524, 340, "Strict Branch Isolation", size=8.5, color=INDIGO_LIGHT)

    c.round_rect(714, 298, 188, 60, r=12, fill=SLATE_950, alpha=0.58)
    c.text(728, 308, "MOTION & POLISH", size=7.8, color=EMERALD_LIGHT, bold=True)
    c.text(728, 323, "Material 3 + Lottie", size=11.5, color=WHITE, bold=True)
    c.text(728, 340, "4 Palettes + Dark Mode", size=8.5, color=INDIGO_LIGHT)

    # Bottom 4 headline stat tiles
    stats = [
        ("12 Modules", "End-to-end retail workflows", INDIGO_LIGHT, INDIGO),
        ("5 Chart Views", "Tabbed comparison analytics", EMERALD_LIGHT, EMERALD_DARK),
        ("Offline POS", "Auto-sync billing engine", CYAN_LIGHT, CYAN),
        ("Spark Ready", "Zero mandatory cloud server", AMBER_LIGHT, AMBER_DARK),
    ]
    bw = 206
    for i, (big, sub, bg, fg) in enumerate(stats):
        bx = 44 + i * (bw + 16)
        c.round_rect(bx, 412, bw, 84, r=14, fill=WHITE, alpha=0.95)
        c.round_rect(bx + 12, 424, 6, 60, r=3, fill=fg)
        c.text(bx + 28, 428, big, size=16.5, color=SLATE_900, bold=True)
        c.text(bx + 28, 452, sub, size=9.2, color=SLATE_600)
        c.pill(bx + 28, 470, "PRODUCTION READY", bg=bg, fg=fg, size=7.0, pad_x=7, h=14)

    c.text(44, 514, "Prepared for Client Review  |  Includes Uses, Benefits, Structure, Flow Charts, UI Designs & Animation Guide", size=8.5, color=INDIGO_LIGHT)
    c.text(W - 44, 514, "Page 01 of 10", size=8.5, color=WHITE, bold=True, align="right")
    return c


# ==============================================================================
# SLIDE 2: EXECUTIVE OVERVIEW & REAL-WORLD USES
# ==============================================================================
def build_slide_2():
    c = SlideCanvas(transition=("Push", 0.7))
    draw_chrome(
        c, 2, 10,
        badge="PRODUCT OVERVIEW & USES",
        title="Where & How BillPulse Is Used",
        subtitle="Built for retail chains, service studios, franchises, and multi-counter teams",
        accent1=INDIGO, accent2=PURPLE
    )

    # Left visual summary card with real storefront illustration
    c.round_rect(32, 92, 286, 408, r=16, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
    c.image("IM_SHOP", 44, 104, 262, 178, clip_r=12)
    c.pill(44, 294, "WHAT IS BILLPULSE?", bg=INDIGO_LIGHT, fg=INDIGO, size=8.0, pad_x=9, h=18)
    c.text(44, 319, "One Hub. Every Shop.", size=15.5, color=SLATE_900, bold=True)
    c.text_block(
        44, 342,
        "BillPulse connects business owners (Admin) and shop counter staff (Workers) "
        "through one secure mobile app. Admins manage branches, staff PINs, pricing "
        "catalogs, and analytics while Workers focus strictly on fast, error-free billing.",
        max_w=262, size=9.5, line_h=14.0, color=SLATE_600
    )
    c.round_rect(44, 444, 262, 42, r=10, fill=INDIGO_SOFT)
    c.text(56, 452, "CORE ROLES", size=7.8, color=INDIGO, bold=True)
    c.text(56, 466, "Admin = Full Control   |   Worker = Shop POS Only", size=8.8, color=SLATE_900, bold=True)

    # Right 2x3 Uses grid
    uses = [
        ("01", "Multi-Branch Retail Chains", INDIGO, INDIGO_LIGHT,
         "Track sales, top branches, and staff output across all outlets in real time from one Admin dashboard."),
        ("02", "Salons, Spas & Clinics", PURPLE, PURPLE_LIGHT,
         "Organize Services, Products, and Packages with preset default pricing and soft-delete catalog archiving."),
        ("03", "Fast Counter POS Billing", EMERALD_DARK, EMERALD_LIGHT,
         "Workers tap items, adjust qty with -/+ steppers, apply discounts, pick UPI/Cash/Card/Bank, and share receipts."),
        ("04", "Pop-Up & Low-Signal Stores", CYAN, CYAN_LIGHT,
         "Full Firestore persistent offline cache lets counters bill without internet and auto-sync upon reconnection."),
        ("05", "Verified Staff Accountability", AMBER_DARK, AMBER_LIGHT,
         "Every worker logs in via approved Gmail, verifies their Admin-set 4-digit TPIN, and snaps a live first-login photo."),
        ("06", "Daily Audits & Tax Exports", ROSE, ROSE_LIGHT,
         "Generate Daily, Monthly, Shop-wise, Worker-wise, and Payment-mode reports with one-tap RFC-4180 CSV export."),
    ]
    cw, ch = 294, 126
    for idx, (num, heading, col, bg, desc) in enumerate(uses):
        col_i = idx % 2
        row_i = idx // 2
        ux = 336 + col_i * (cw + 16)
        uy = 92 + row_i * (ch + 15)
        c.round_rect(ux, uy, cw, ch, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
        c.round_rect(ux, uy, 8, ch, r=4, fill=col)
        c.round_rect(ux + 20, uy + 14, 30, 26, r=8, fill=bg)
        c.text(ux + 35, uy + 20, num, size=11.0, color=col, bold=True, align="center")
        c.text(ux + 60, uy + 18, heading, size=12.0, color=SLATE_900, bold=True)
        c.text_block(ux + 20, uy + 50, desc, max_w=cw - 34, size=9.3, line_h=13.8, color=SLATE_600)

    return c


# ==============================================================================
# SLIDE 3: BUSINESS BENEFITS & ROI
# ==============================================================================
def build_slide_3():
    c = SlideCanvas(transition=("Wipe", 0.7))
    draw_chrome(
        c, 3, 10,
        badge="BUSINESS VALUE & ROI",
        title="Key Benefits for Business Owners & Teams",
        subtitle="Measurable operational gains in speed, accuracy, fraud prevention, and cost savings",
        accent1=EMERALD_DARK, accent2=INDIGO
    )

    benefits = [
        ("ZERO DATA LOSS", "Offline-First Cloud Reliability", EMERALD_DARK, EMERALD_LIGHT,
         "Never stop billing during Wi-Fi outages. Bills save immediately to local encrypted Firestore cache with pending-sync badges and upload automatically."),
        ("FRAUD PREVENTION", "Shop Isolation & Audit Trail", ROSE, ROSE_LIGHT,
         "Workers only see their assigned shop and cannot edit or delete submitted bills. Admins can deactivate a worker or activate a kill-switch instantly."),
        ("ZERO SERVER COST", "Spark-Plan Friendly Cloud", INDIGO, INDIGO_LIGHT,
         "Engineered to run smoothly on Firebase Spark plan with zero dedicated backend servers, compressed profile photos, and client-side CSV generation."),
        ("FASTER DECISIONS", "5-Way Visual Comparison", PURPLE, PURPLE_LIGHT,
         "Switch instantly between Trends, Branches, Staff, Catalog, and Payments tabs to identify peak weekdays, top sellers, and discount leakage."),
        ("PAPERLESS POS", "Instant Digital Receipts", CYAN, CYAN_LIGHT,
         "Share crisp formatted invoices via WhatsApp, SMS, or Email directly from the Bill Generated screen or anytime later from Bill History."),
        ("30-SEC ONBOARDING", "Zero Training Overhead", AMBER_DARK, AMBER_LIGHT,
         "Direct Google Sign-In, clean Material 3 navigation, quantity steppers, and instant validation let new counter staff start billing in under a minute."),
    ]
    bw, bh = 288, 140
    for idx, (tag, heading, col, bg, desc) in enumerate(benefits):
        ci = idx % 3
        ri = idx // 3
        bx = 32 + ci * (bw + 16)
        by = 92 + ri * (bh + 14)
        c.round_rect(bx, by, bw, bh, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
        c.gradient_round_rect(bx, by, bw, 6, col, INDIGO, r=3, angle="horizontal")
        c.pill(bx + 14, by + 16, tag, bg=bg, fg=col, size=7.5, pad_x=8, h=16)
        c.text(bx + 14, by + 39, heading, size=12.0, color=SLATE_900, bold=True)
        c.text_block(bx + 14, by + 60, desc, max_w=bw - 28, size=9.0, line_h=13.2, color=SLATE_600)

    # Bottom Before vs After Value Comparison Strip
    c.round_rect(32, 404, W - 64, 96, r=14, fill=SLATE_900)
    c.text(50, 416, "TRANSFORMATION IMPACT: BEFORE vs. WITH BILLPULSE", size=9.0, color=CYAN_LIGHT, bold=True)

    rows = [
        ("Daily Reconciliation", "Manual paper tallies & WhatsApp photos", "Automated live dashboard + 1-tap CSV"),
        ("Staff Access Control", "Shared passwords, hard to revoke", "Individual Gmail + 4-digit TPIN + live revoke"),
        ("Multi-Shop Insights", "End-of-month spreadsheet guesswork", "5-tab interactive charts & branch rankings"),
    ]
    col_x = [50, 270, 580]
    for idx, (metric, before, after) in enumerate(rows):
        ry = 438 + idx * 19
        c.text(col_x[0], ry, metric, size=9.2, color=WHITE, bold=True)
        c.circle(col_x[1] - 10, ry + 5, 3.2, fill=ROSE)
        c.text(col_x[1], ry, before, size=8.8, color=SLATE_300)
        c.arrow(col_x[2] - 28, ry + 5, col_x[2] - 10, ry + 5, color=EMERALD, lw=1.4, head=4.5)
        c.text(col_x[2], ry, after, size=9.0, color=EMERALD_LIGHT, bold=True)

    return c


# ==============================================================================
# SLIDE 4: END-TO-END APPLICATION FLOW CHART
# ==============================================================================
def build_slide_4():
    c = SlideCanvas(transition=("Split", 0.7))
    draw_chrome(
        c, 4, 10,
        badge="USER JOURNEY & LOGIC",
        title="End-to-End Application Flow Chart",
        subtitle="Direct sign-in, strict zero-trust authorization, role routing, and live governance",
        accent1=INDIGO, accent2=CYAN
    )

    # Background swimlane panels
    c.round_rect(32, 88, 896, 112, r=12, fill=INDIGO_SOFT, stroke=INDIGO_LIGHT, lw=1.0)
    c.text(44, 96, "1. LAUNCH & AUTHENTICATION GATE", size=8.0, color=INDIGO, bold=True)

    c.round_rect(32, 212, 440, 144, r=12, fill=PURPLE_LIGHT, alpha=0.55, stroke=PURPLE, lw=0.8)
    c.text(44, 220, "2A. ADMIN COMMAND PORTAL", size=8.0, color=PURPLE, bold=True)

    c.round_rect(488, 212, 440, 144, r=12, fill=EMERALD_LIGHT, alpha=0.55, stroke=EMERALD_DARK, lw=0.8)
    c.text(698, 220, "2B. WORKER SHOP-ISOLATED PORTAL", size=8.0, color=EMERALD_DARK, bold=True)

    c.round_rect(32, 368, 896, 130, r=12, fill=WHITE, stroke=SLATE_200, lw=1.0)
    c.text(44, 376, "3. LIVE RUNTIME GOVERNANCE & SECURITY CHECKS", size=8.0, color=ROSE, bold=True)

    # Helper for flow boxes
    def fbox(x, y, w, h, title, sub, fill=WHITE, border=INDIGO, title_col=SLATE_900):
        c.round_rect(x, y, w, h, r=10, fill=fill, stroke=border, lw=1.5, shadow=True)
        if sub:
            c.text(x + w / 2, y + 12, title, size=9.5, color=title_col, bold=True, align="center")
            c.text(x + w / 2, y + 27, sub, size=7.8, color=SLATE_600 if fill == WHITE else INDIGO_LIGHT, align="center")
        else:
            c.text(x + w / 2, y + (h - 10.0) / 2.0, title, size=9.5, color=title_col, bold=True, align="center")

    # Row 1: Launch -> Direct Login -> Terms/Biometric -> Auth Decision -> Denied
    fbox(46, 116, 132, 54, "Lottie Splash", "Auto-init & theme", fill=INDIGO, border=INDIGO_DARK, title_col=WHITE)
    c.arrow(178, 143, 204, 143, color=INDIGO)

    fbox(204, 116, 148, 54, "Direct Google Sign-In", "Credential Manager + Terms", fill=WHITE, border=INDIGO)
    c.arrow(352, 143, 378, 143, color=INDIGO)

    fbox(378, 116, 136, 54, "Biometric Lock", "Optional API-safe check", fill=WHITE, border=CYAN)
    c.arrow(514, 143, 550, 143, color=INDIGO)

    # Decision diamond: Role / Allowlist?
    c.diamond(616, 143, 66, 34, fill=AMBER_LIGHT, stroke=AMBER_DARK, lw=1.6)
    c.text(616, 133, "Authorized?", size=8.8, color=SLATE_900, bold=True, align="center")
    c.text(616, 146, "Admin / Active", size=7.4, color=AMBER_DARK, align="center")

    # Right branch -> Login Denied
    c.arrow(682, 143, 738, 143, color=ROSE)
    c.text(710, 128, "NO", size=8.0, color=ROSE, bold=True, align="center")
    fbox(738, 116, 174, 54, "LOGIN DENIED", "Immediate sign-out + notice", fill=ROSE, border=ROSE, title_col=WHITE)

    # Down-left branch -> Admin Portal
    c.line(586, 162, 586, 194, color=PURPLE, lw=1.6)
    c.line(586, 194, 250, 194, color=PURPLE, lw=1.6)
    c.arrow(250, 194, 250, 236, color=PURPLE, lw=1.6)
    c.text(420, 180, "ADMIN EMAIL (Auto-Provisioned)", size=7.8, color=PURPLE, bold=True, align="center")

    # Down-right branch -> Worker Portal
    c.line(646, 162, 646, 194, color=EMERALD_DARK, lw=1.6)
    c.line(646, 194, 578, 194, color=EMERALD_DARK, lw=1.6)
    c.arrow(578, 194, 578, 240, color=EMERALD_DARK, lw=1.6)
    c.text(715, 180, "ACTIVE INVITED WORKER", size=7.8, color=EMERALD_DARK, bold=True, align="center")

    # Row 2A: Admin Portal Flow
    fbox(46, 238, 130, 50, "Admin Home Hub", "KPIs + Revenue Pulse", fill=PURPLE, border=PURPLE, title_col=WHITE)
    c.arrow(176, 263, 200, 263, color=PURPLE)
    fbox(200, 238, 124, 50, "5-Tab Analytics", "Trends/Branch/Staff...", fill=WHITE, border=PURPLE)
    c.arrow(324, 263, 344, 263, color=PURPLE)
    fbox(344, 238, 114, 50, "Reports & CSV", "5 groupings + export", fill=WHITE, border=PURPLE)

    # Admin Management sub-modules strip
    for i, lbl in enumerate(["Shops", "Workers", "Catalog", "History", "Control", "Settings"]):
        sx = 46 + i * 69
        c.round_rect(sx, 304, 63, 36, r=8, fill=WHITE, stroke=PURPLE, lw=1.0)
        c.text(sx + 31.5, 317, lbl, size=8.2, color=PURPLE, bold=True, align="center")

    # Row 2B: Worker Portal Flow
    c.diamond(578, 272, 68, 32, fill=AMBER_LIGHT, stroke=AMBER_DARK, lw=1.5)
    c.text(578, 262, "1st Login?", size=8.5, color=SLATE_900, bold=True, align="center")
    c.text(578, 275, "Photo Done?", size=7.3, color=AMBER_DARK, align="center")

    # First login NO -> TPIN + Photo
    c.arrow(578, 304, 578, 314, color=AMBER_DARK)
    fbox(504, 314, 152, 34, "TPIN + Live Camera", "", fill=AMBER, border=AMBER_DARK, title_col=WHITE)
    c.arrow(656, 331, 692, 331, color=EMERALD_DARK)
    c.line(692, 331, 692, 272, color=EMERALD_DARK, lw=1.5)

    # Verified -> Worker Home -> New Bill -> Digital Receipt
    c.arrow(646, 272, 698, 272, color=EMERALD_DARK)
    fbox(698, 240, 104, 52, "Worker Home", "Shop KPIs", fill=EMERALD_DARK, border=EMERALD_DEEP, title_col=WHITE)
    c.arrow(802, 266, 820, 266, color=EMERALD_DARK)
    fbox(820, 240, 96, 52, "New Bill POS", "Receipt & Share", fill=WHITE, border=EMERALD_DARK)

    for i, lbl in enumerate(["Shop History", "Profile + PIN", "Themes"]):
        sx = 698 + i * 74
        c.round_rect(sx, 308, 68, 34, r=8, fill=WHITE, stroke=EMERALD_DARK, lw=1.0)
        c.text(sx + 34, 320, lbl, size=8.0, color=EMERALD_DARK, bold=True, align="center")

    # Row 3: Governance & Live Events
    gov_items = [
        ("Admin Kill-Switch", "Workspace or Global toggle immediately redirects active workers to Maintenance Lock Screen.", ROSE, ROSE_LIGHT),
        ("Live Worker Deactivation", "Toggling a worker INACTIVE revokes Firestore access and ends their live session immediately.", AMBER_DARK, AMBER_LIGHT),
        ("Inactive Shop Guard", "Deactivated shops automatically pause worker billing with a clear branch notice.", INDIGO, INDIGO_LIGHT),
        ("Offline Auto-Sync", "Bills queued offline display pending badges and sync seamlessly when connection resumes.", EMERALD_DARK, EMERALD_LIGHT),
    ]
    gw = 208
    for i, (gt, gd, col, bg) in enumerate(gov_items):
        gx = 46 + i * (gw + 12)
        c.round_rect(gx, 398, gw, 86, r=10, fill=bg, stroke=col, lw=1.0)
        c.text(gx + 10, 408, gt, size=9.5, color=col, bold=True)
        c.text_block(gx + 10, 425, gd, max_w=gw - 20, size=8.2, line_h=11.8, color=SLATE_800)

    return c


# ==============================================================================
# SLIDE 5: SYSTEM ARCHITECTURE & 12-MODULE STRUCTURE
# ==============================================================================
def build_slide_5():
    c = SlideCanvas(transition=("Push", 0.7))
    draw_chrome(
        c, 5, 10,
        badge="TECHNICAL ARCHITECTURE",
        title="System Structure & 12-Module Architecture",
        subtitle="Clean MVVM layers in Kotlin, Jetpack Compose Material 3, Coroutines Flow & Firebase",
        accent1=INDIGO_DARK, accent2=INDIGO
    )

    # Left: 4-Layer Architecture Stack
    c.text(32, 88, "4-TIER CLEAN MVVM ARCHITECTURE", size=9.5, color=INDIGO, bold=True)
    layers = [
        ("LAYER 1: PRESENTATION (JETPACK COMPOSE + MATERIAL 3)", INDIGO, INDIGO_LIGHT,
         "Adaptive Phone NavigationBar & Tablet NavigationRail - GlassCard UI - Custom Canvas Charts - Lottie Animations"),
        ("LAYER 2: STATE & DOMAIN (VIEWMODELS + STATEFLOW)", PURPLE, PURPLE_LIGHT,
         "AuthViewModel - AdminWorkspaceViewModel - WorkerWorkspaceViewModel - ThemeViewModel - Sealed UiState<T>"),
        ("LAYER 3: REPOSITORY & LOCAL ENGINE (OFFLINE-FIRST)", EMERALD_DARK, EMERALD_LIGHT,
         "BillPulseRepository - Currency Rounding - DataStore Preferences - Image Compression & Storage/Base64 Fallback"),
        ("LAYER 4: FIREBASE CLOUD & ZERO-TRUST SECURITY", SLATE_800, SLATE_100,
         "Firebase Auth (Google Sign-In) - Cloud Firestore (Persistent Disk Cache) - Firebase Storage - App Check"),
    ]
    for i, (lt, col, bg, desc) in enumerate(layers):
        ly = 108 + i * 96
        c.round_rect(32, ly, 434, 78, r=12, fill=WHITE, stroke=col, lw=1.5, shadow=True)
        c.round_rect(32, ly, 434, 24, r=8, fill=col)
        c.text(44, ly + 7, lt, size=8.3, color=WHITE, bold=True)
        c.text_block(44, ly + 33, desc, max_w=410, size=8.8, line_h=13.0, color=SLATE_800)
        if i < 3:
            c.arrow(249, ly + 78, 249, ly + 96, color=col, lw=1.6, head=5.5)

    # Right: All 12 App Modules Structured Grid
    c.text(490, 88, "ALL 12 INTEGRATED APPLICATION MODULES", size=9.5, color=INDIGO, bold=True)
    modules = [
        ("M01", "Auth & Security", "Splash, Google Sign-In, Biometric, Terms", INDIGO),
        ("M02", "Admin Dashboard", "KPIs, Revenue Pulse, 6-Tile Hub", PURPLE),
        ("M03", "Shop Management", "Branch CRUD, search, Active toggle", CYAN),
        ("M04", "Worker Directory", "Invite Gmail, TPIN, PIN reset, status", EMERALD_DARK),
        ("M05", "Product Master", "Services/Products/Packages, soft-delete", AMBER_DARK),
        ("M06", "POS New Billing", "Qty stepper, discount, Lottie receipt", ROSE),
        ("M07", "Bill History", "Search, Daily/Monthly filter, share", INDIGO),
        ("M08", "5-Tab Analytics", "Trends, Branches, Staff, Catalog, Pay", PURPLE),
        ("M09", "Reports & CSV", "5 grouped reports + RFC-4180 export", CYAN),
        ("M10", "Worker Experience", "First-login TPIN/Photo + Worker Home", EMERALD_DARK),
        ("M11", "Profile & Themes", "PIN change, 4 palettes, Dark/Light", AMBER_DARK),
        ("M12", "Admin Control", "Kill-switches, Daily Backup, Audit log", ROSE),
    ]
    mw, mh = 212, 60
    for idx, (code, name, desc, col) in enumerate(modules):
        ci = idx % 2
        ri = idx // 2
        mx = 490 + ci * (mw + 14)
        my = 108 + ri * (mh + 6)
        c.round_rect(mx, my, mw, mh, r=10, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
        c.round_rect(mx + 8, my + 10, 34, 20, r=6, fill=col)
        c.text(mx + 25, my + 15, code, size=8.0, color=WHITE, bold=True, align="center")
        c.text(mx + 50, my + 12, name, size=9.8, color=SLATE_900, bold=True)
        c.text(mx + 10, my + 37, desc, size=7.8, color=SLATE_600)

    return c


# ==============================================================================
# SLIDE 6: DATABASE ER SCHEMA & ZERO-TRUST SECURITY
# ==============================================================================
def build_slide_6():
    c = SlideCanvas(transition=("Wipe", 0.7))
    draw_chrome(
        c, 6, 10,
        badge="CLOUD DATA & SECURITY",
        title="Firestore Database Schema & Zero-Trust Rules",
        subtitle="7 structured collections with field-level schema validation and verified-email isolation",
        accent1=SLATE_800, accent2=INDIGO
    )

    def db_box(x, y, w, h, title, fields, col):
        c.round_rect(x, y, w, h, r=10, fill=WHITE, stroke=col, lw=1.4, shadow=True)
        c.round_rect(x, y, w, 22, r=7, fill=col)
        c.text(x + 10, y + 6, title, size=8.6, color=WHITE, bold=True, mono=True)
        cy = y + 30
        for f in fields:
            c.text(x + 10, cy, f, size=7.8, color=SLATE_800, mono=True)
            cy += 12.2

    # Top Row: app_config, workspaces, audit_logs
    db_box(32, 92, 220, 104, "/app_config/global", [
        "maintenanceMode: bool",
        "maintenanceMessage: str",
        "backupEnabled: bool",
        "lastBackupDate: YYYY-MM-DD",
        "updatedBy, updatedAt"
    ], ROSE)

    db_box(356, 92, 250, 114, "/workspaces/{ownerId}", [
        "ownerId, ownerEmail, ownerName",
        "businessName: str",
        "workerEmails: string[]",
        "maintenanceMode: bool",
        "lastBackupAt, createdAt"
    ], INDIGO)

    db_box(704, 92, 224, 104, "/audit_logs/{logId}", [
        "ownerId, actorUid",
        "actorName, actorRole",
        "action: CREATE_SALE | ...",
        "details: str (immutable)",
        "createdAt (ServerTimestamp)"
    ], SLATE_800)

    # Bottom Row: shops, workers, catalog_items, sales
    db_box(32, 240, 206, 122, "/shops/{shopId}", [
        "ownerId, shopName",
        "address, phone",
        "status: ACTIVE | INACTIVE",
        "memberEmails: string[]",
        "memberUids: string[]",
        "createdAt, updatedAt"
    ], CYAN)

    db_box(258, 240, 214, 122, "/workers/{workerId}", [
        "ownerId, shopId, shopName",
        "workerUid, employeeId",
        "name, email, mobile",
        "pin (4-digit), status",
        "firstLoginDone, photoUrl",
        "totalSales, joiningDate"
    ], EMERALD_DARK)

    db_box(492, 240, 204, 122, "/catalog_items/{id}", [
        "ownerId, category",
        "name, description",
        "price: number (>= 0)",
        "active: bool (soft-delete)",
        "memberEmails: string[]",
        "createdAt, updatedAt"
    ], PURPLE)

    db_box(716, 240, 212, 122, "/sales/{saleId}", [
        "ownerId, shopId, workerId",
        "billNumber (INV-XXX-...)",
        "itemName, category, qty",
        "unitPrice, discount, amount",
        "paymentMode, date, month",
        "notes, createdAt (immutable)"
    ], AMBER_DARK)

    # Relationship arrows
    c.arrow(481, 206, 481, 224, color=INDIGO, lw=1.4, head=4.5)
    c.line(135, 224, 822, 224, color=INDIGO, lw=1.2)
    for tx in [135, 365, 594, 822]:
        c.arrow(tx, 224, tx, 240, color=INDIGO, lw=1.2, head=4.5)
    c.arrow(238, 300, 258, 300, color=EMERALD_DARK, lw=1.3, head=4.5)
    c.arrow(606, 144, 704, 144, color=SLATE_600, lw=1.2, head=4.5, dashed=True)
    c.arrow(252, 144, 356, 144, color=ROSE, lw=1.2, head=4.5, dashed=True)

    # Bottom 4 Security Pillars
    pillars = [
        ("Verified Email RBAC", "Strict Google Sign-In allowlist. Anonymous auth is disabled; unauthorized Gmail accounts are blocked instantly.", INDIGO, INDIGO_LIGHT),
        ("Branch-Level Isolation", "Firestore rules enforce shopId & memberEmails matching so workers can never view another shop's bills.", EMERALD_DARK, EMERALD_LIGHT),
        ("Immutable Financial Ledgers", "Sales and Audit Logs are create-only. Catalog items use soft-delete (active=false) to preserve history.", PURPLE, PURPLE_LIGHT),
        ("Verified Security Rules", "Automated Firestore Emulator rules suite validates Admin lifecycle, worker isolation, and spoofing denial.", ROSE, ROSE_LIGHT),
    ]
    pw = 214
    for i, (pt, pd, col, bg) in enumerate(pillars):
        px = 32 + i * (pw + 13.3)
        c.round_rect(px, 382, pw, 114, r=12, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
        c.round_rect(px + 12, 394, pw - 24, 22, r=6, fill=bg)
        c.text(px + pw / 2, 400, pt, size=8.6, color=col, bold=True, align="center")
        c.text_block(px + 12, 425, pd, max_w=pw - 24, size=8.4, line_h=12.4, color=SLATE_600)

    return c


# ==============================================================================
# SLIDE 7: UI / UX DESIGN SYSTEM & COLOR PALETTES
# ==============================================================================
def build_slide_7():
    c = SlideCanvas(transition=("Dissolve", 0.7))
    draw_chrome(
        c, 7, 10,
        badge="VISUAL DESIGN SYSTEM",
        title="Color Palettes, Typography & Material 3 Language",
        subtitle="4 switchable brand themes, Light/Dark/System modes, Glassmorphic surfaces & 8dp spatial rhythm",
        accent1=PURPLE, accent2=INDIGO
    )

    # Top section: 4 Built-in Theme Palettes
    c.text(32, 88, "4 DYNAMIC IN-APP THEME PALETTES (PERSISTED VIA DATASTORE)", size=9.2, color=INDIGO, bold=True)
    palettes = [
        ("Indigo Pulse", "Default Executive", INDIGO, EMERALD, CYAN, BG_LIGHT,
         ["#4338CA", "#10B981", "#06B6D4"]),
        ("Emerald Mint", "Fresh Commerce", EMERALD_DARK, INDIGO, EMERALD, EMERALD_LIGHT,
         ["#059669", "#4338CA", "#10B981"]),
        ("Royal Purple", "Boutique Luxury", PURPLE, EMERALD, PURPLE_LIGHT, PURPLE_LIGHT,
         ["#7C3AED", "#10B981", "#EDE9FE"]),
        ("Dark Slate", "Night Operations", SLATE_950, SLATE_800, hx("#34D399"), SLATE_950,
         ["#0B1120", "#1E293B", "#34D399"]),
    ]
    pw = 214
    for i, (pname, psub, c1, c2, c3, surface_c, hexes) in enumerate(palettes):
        px = 32 + i * (pw + 13.3)
        c.round_rect(px, 106, pw, 152, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
        # Gradient banner preview
        c.gradient_round_rect(px + 10, 116, pw - 20, 56, c1, c2, r=10, angle="horizontal")
        c.text(px + 20, 128, pname, size=11.5, color=WHITE, bold=True)
        c.text(px + 20, 145, psub, size=8.2, color=WHITE, alpha=0.88)
        # Swatch dots + hex codes
        for j, (sc, hcode) in enumerate(zip([c1, c2, c3], hexes)):
            sx = px + 16 + j * 64
            c.round_rect(sx, 184, 52, 32, r=7, fill=sc, stroke=SLATE_200, lw=0.6)
            c.text(sx + 26, 222, hcode, size=7.6, color=SLATE_600, mono=True, align="center")
        c.pill(px + 14, 236, "LIGHT + DARK", bg=SLATE_100, fg=SLATE_800, size=7.0, pad_x=7, h=14)

    # Bottom Left: Typography & Semantic Colors
    c.round_rect(32, 274, 444, 224, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
    c.text(48, 288, "TYPOGRAPHY HIERARCHY & SEMANTIC ACCENTS", size=9.2, color=INDIGO, bold=True)
    c.text(48, 310, "Plus Jakarta Sans  -  Display & Headlines", size=15.0, color=SLATE_900, bold=True)
    c.text(48, 333, "Inter UI  -  Clean body copy, labels & form controls", size=10.5, color=SLATE_600)
    c.text(48, 353, "JetBrains Mono  -  Rs. 1,45,820.00  |  INV-CEN-261122-4812", size=10.0, color=INDIGO, mono=True)

    c.line(48, 376, 460, 376, color=SLATE_200, lw=0.8)
    c.text(48, 386, "SEMANTIC STATUS TOKENS", size=8.2, color=SLATE_500, bold=True)
    sems = [
        ("Success / Synced", EMERALD, EMERALD_LIGHT),
        ("Warning / Pending", AMBER_DARK, AMBER_LIGHT),
        ("Error / Denied", ROSE, ROSE_LIGHT),
        ("Info / Analytics", CYAN, CYAN_LIGHT),
    ]
    for i, (sl, sc, sbg) in enumerate(sems):
        sx = 48 + (i % 2) * 204
        sy = 406 + (i // 2) * 40
        c.round_rect(sx, sy, 192, 32, r=8, fill=sbg)
        c.circle(sx + 16, sy + 16, 6, fill=sc)
        c.text(sx + 30, sy + 10, sl, size=9.0, color=sc, bold=True)

    # Bottom Right: Component & Adaptive Layout System
    c.round_rect(492, 274, 436, 224, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
    c.text(508, 288, "MATERIAL 3 COMPONENTS & ADAPTIVE ERGONOMICS", size=9.2, color=PURPLE, bold=True)
    specs = [
        ("Glassmorphic Cards", "Translucent surfaces with 16dp-20dp rounded corners, soft elevation & crisp borders."),
        ("Gradient Headers", "Role-aware branded headers with live status pills (ADMIN HUB, SHOP ISOLATED, OFFLINE READY)."),
        ("Adaptive Breakpoints", "Compact phones use Bottom NavigationBar; Tablets >= 600dp switch automatically to NavigationRail."),
        ("Accessibility First", "Minimum 48dp touch targets, semantic content descriptions, high-contrast Light & Dark themes."),
        ("Edge-to-Edge Polish", "Full WindowInsets padding across status bars, gesture navigation bars, and soft keyboards."),
    ]
    sy = 312
    for st, sd in specs:
        c.circle(516, sy + 6, 4, fill=PURPLE)
        c.text(528, sy, st, size=9.6, color=SLATE_900, bold=True)
        c.text_block(528, sy + 13, sd, max_w=386, size=8.4, line_h=11.5, color=SLATE_600)
        sy += 36

    return c


# ==============================================================================
# SLIDE 8: HIGH-FIDELITY APP SCREEN DESIGNS (4 PHONE MOCKUPS)
# ==============================================================================
def build_slide_8():
    c = SlideCanvas(transition=("Push", 0.7))
    draw_chrome(
        c, 8, 10,
        badge="UI SCREEN SHOWCASE",
        title="Key Mobile Screen Designs (Admin & Worker)",
        subtitle="High-fidelity preview of core interfaces across authentication, dashboard, analytics & billing",
        accent1=INDIGO, accent2=EMERALD
    )

    def phone_frame(x, y, w, h, caption, tag_col):
        # Outer device bezel
        c.round_rect(x, y, w, h, r=20, fill=SLATE_900, shadow=True)
        # Inner screen
        c.round_rect(x + 6, y + 6, w - 12, h - 12, r=15, fill=BG_LIGHT)
        # Speaker notch
        c.round_rect(x + w / 2 - 22, y + 10, 44, 6, r=3, fill=SLATE_800)
        # Caption pill below phone
        c.pill(x + w / 2, y + h + 8, caption, bg=WHITE, fg=tag_col, size=8.5, pad_x=10, h=19, align="center")
        return x + 6, y + 20, w - 12, h - 26

    pw, ph = 204, 376
    xs = [32, 260, 488, 716]

    # --- Phone 1: Direct Google Sign-In ---
    sx, sy, sw, sh = phone_frame(xs[0], 92, pw, ph, "1. Direct Google Sign-In", INDIGO)
    c.image("IM_HERO", sx + 10, sy + 8, sw - 20, 96, clip_r=10)
    c.round_rect(sx + 10, sy + 114, sw - 20, 186, r=12, fill=WHITE, stroke=SLATE_200, lw=0.8)
    c.pill(sx + sw / 2, sy + 124, "BILLPULSE ACCESS", bg=INDIGO_LIGHT, fg=INDIGO, size=6.8, pad_x=7, h=13, align="center")
    c.text(sx + sw / 2, sy + 144, "Sign In to BillPulse", size=11.0, color=SLATE_900, bold=True, align="center")
    c.text(sx + sw / 2, sy + 165, "Authorized Admin & Staff only", size=7.8, color=SLATE_600, align="center")
    c.text(sx + sw / 2, sy + 178, "Role-based Google Sign-In", size=7.4, color=SLATE_500, align="center")
    # Terms checkbox row
    c.round_rect(sx + 18, sy + 196, 11, 11, r=2.5, fill=EMERALD)
    c.text(sx + 34, sy + 196, "Terms & Conditions accepted", size=7.2, color=SLATE_800)
    # Google CTA button
    c.gradient_round_rect(sx + 18, sy + 220, sw - 36, 30, INDIGO, PURPLE, r=9, angle="horizontal")
    c.text(sx + sw / 2, sy + 230, "Continue with Google", size=8.6, color=WHITE, bold=True, align="center")
    c.round_rect(sx + 18, sy + 260, sw - 36, 28, r=8, fill=EMERALD_LIGHT)
    c.text(sx + sw / 2, sy + 269, "Biometric Lock Ready", size=7.5, color=EMERALD_DARK, bold=True, align="center")

    # --- Phone 2: Admin Home Dashboard ---
    sx, sy, sw, sh = phone_frame(xs[1], 92, pw, ph, "2. Admin Home Dashboard", PURPLE)
    c.gradient_round_rect(sx + 6, sy + 4, sw - 12, 54, INDIGO, EMERALD, r=11, angle="horizontal")
    c.text(sx + 14, sy + 14, "ADMIN HUB", size=6.4, color=EMERALD_LIGHT, bold=True)
    c.text(sx + 14, sy + 25, "Good morning, Admin", size=9.8, color=WHITE, bold=True)
    c.text(sx + 14, sy + 40, "BillPulse Retail Group", size=7.2, color=INDIGO_LIGHT)
    # Revenue Pulse card + Sparkline
    c.round_rect(sx + 8, sy + 64, sw - 16, 86, r=10, fill=WHITE, stroke=SLATE_200, lw=0.7)
    c.text(sx + 16, sy + 72, "REVENUE PULSE (7D)", size=6.8, color=SLATE_500, bold=True)
    c.text(sx + 16, sy + 84, "Rs. 1,84,500", size=12.5, color=INDIGO, bold=True)
    spark = [(sx + 16 + i * 26, sy + 136 - v) for i, v in enumerate([8, 16, 12, 24, 19, 28, 34])]
    c.polyline(spark, color=EMERALD, lw=1.8, fill_area_bottom_y=sy + 142, fill_color=EMERALD, fill_alpha=0.18)
    # 2x3 Management Hub Grid
    c.text(sx + 10, sy + 158, "MANAGEMENT HUB", size=6.8, color=SLATE_600, bold=True)
    tiles = [("Shops", INDIGO), ("Staff", EMERALD_DARK), ("Catalog", PURPLE),
             ("Analytics", CYAN), ("Reports", AMBER_DARK), ("Control", ROSE)]
    for i, (tl, tc) in enumerate(tiles):
        tx = sx + 8 + (i % 3) * 59
        ty = sy + 172 + (i // 3) * 54
        c.round_rect(tx, ty, 54, 48, r=9, fill=WHITE, stroke=SLATE_200, lw=0.6)
        c.circle(tx + 27, ty + 18, 9, fill=tc, alpha=0.16)
        c.circle(tx + 27, ty + 18, 4, fill=tc)
        c.text(tx + 27, ty + 32, tl, size=7.0, color=SLATE_900, bold=True, align="center")
    # Bottom nav
    c.round_rect(sx + 4, sy + sh - 32, sw - 8, 28, r=8, fill=WHITE, stroke=SLATE_200, lw=0.6)
    for i, nl in enumerate(["Home", "Hist", "Stats", "Prof", "Set"]):
        c.text(sx + 20 + i * 36, sy + sh - 21, nl, size=6.6, color=INDIGO if i == 0 else SLATE_500, bold=(i == 0), align="center")

    # --- Phone 3: 5-Tab Analytics ---
    sx, sy, sw, sh = phone_frame(xs[2], 92, pw, ph, "3. 5-Tab Comparison Analytics", CYAN)
    c.gradient_round_rect(sx + 6, sy + 4, sw - 12, 46, PURPLE, INDIGO, r=11, angle="horizontal")
    c.text(sx + 14, sy + 14, "Business Analytics", size=10.0, color=WHITE, bold=True)
    c.text(sx + 14, sy + 29, "Compare Trends, Shops & Staff", size=7.0, color=INDIGO_LIGHT)
    # 5 Comparison Tab Buttons (Non-scrolling switcher)
    tabs = ["Trend", "Shop", "Staff", "Cat", "Pay"]
    for i, tb in enumerate(tabs):
        tx = sx + 8 + i * 35.5
        c.round_rect(tx, sy + 56, 33, 20, r=6, fill=INDIGO if i == 4 else WHITE, stroke=SLATE_200, lw=0.6)
        c.text(tx + 16.5, sy + 62, tb, size=6.5, color=WHITE if i == 4 else SLATE_600, bold=True, align="center")
    # Donut Chart Card
    c.round_rect(sx + 8, sy + 84, sw - 16, 118, r=10, fill=WHITE, stroke=SLATE_200, lw=0.7)
    c.text(sx + 16, sy + 92, "Payment Mode Share", size=8.0, color=SLATE_900, bold=True)
    c.donut_chart(sx + 56, sy + 148, 34, 19, [(0.48, INDIGO), (0.28, EMERALD), (0.15, PURPLE), (0.09, AMBER)])
    for j, (pl, pct, pc) in enumerate([("UPI", "48%", INDIGO), ("Cash", "28%", EMERALD), ("Card", "15%", PURPLE), ("Bank", "9%", AMBER)]):
        ly = sy + 116 + j * 18
        c.circle(sx + 106, ly + 4, 3.5, fill=pc)
        c.text(sx + 114, ly, f"{pl}  {pct}", size=7.4, color=SLATE_800, bold=True)
    # Bar comparison card
    c.round_rect(sx + 8, sy + 210, sw - 16, 100, r=10, fill=WHITE, stroke=SLATE_200, lw=0.7)
    c.text(sx + 16, sy + 218, "Weekday Performance", size=8.0, color=SLATE_900, bold=True)
    bars = [28, 36, 32, 44, 52, 62, 48]
    for i, bh in enumerate(bars):
        bx = sx + 18 + i * 23
        c.round_rect(bx, sy + 298 - bh, 14, bh, r=3, fill=CYAN if i == 5 else INDIGO_LIGHT)
    c.round_rect(sx + 4, sy + sh - 32, sw - 8, 28, r=8, fill=WHITE, stroke=SLATE_200, lw=0.6)
    for i, nl in enumerate(["Home", "Hist", "Stats", "Prof", "Set"]):
        c.text(sx + 20 + i * 36, sy + sh - 21, nl, size=6.6, color=INDIGO if i == 2 else SLATE_500, bold=(i == 2), align="center")

    # --- Phone 4: Worker New Bill & Receipt ---
    sx, sy, sw, sh = phone_frame(xs[3], 92, pw, ph, "4. Worker POS & Receipt", EMERALD_DARK)
    c.gradient_round_rect(sx + 6, sy + 4, sw - 12, 46, EMERALD_DARK, INDIGO, r=11, angle="horizontal")
    c.text(sx + 14, sy + 14, "New Billing", size=10.0, color=WHITE, bold=True)
    c.text(sx + 14, sy + 29, "Central Mall  -  OFFLINE READY", size=6.8, color=EMERALD_LIGHT)
    # Form preview
    c.round_rect(sx + 8, sy + 58, sw - 16, 134, r=10, fill=WHITE, stroke=SLATE_200, lw=0.7)
    c.text(sx + 16, sy + 66, "Item: Express Haircut", size=8.0, color=SLATE_900, bold=True)
    # Qty Stepper row
    c.round_rect(sx + 16, sy + 84, 24, 22, r=6, fill=INDIGO_LIGHT)
    c.text(sx + 28, sy + 90, "-", size=10.0, color=INDIGO, bold=True, align="center")
    c.round_rect(sx + 46, sy + 84, 52, 22, r=6, fill=SLATE_100)
    c.text(sx + 72, sy + 91, "Qty: 2", size=7.8, color=SLATE_900, bold=True, align="center")
    c.round_rect(sx + 104, sy + 84, 24, 22, r=6, fill=INDIGO_LIGHT)
    c.text(sx + 116, sy + 90, "+", size=10.0, color=INDIGO, bold=True, align="center")
    # Payment chips
    for i, pm in enumerate(["Cash", "UPI", "Card"]):
        c.round_rect(sx + 16 + i * 54, sy + 116, 48, 18, r=6, fill=EMERALD if i == 1 else SLATE_100)
        c.text(sx + 40 + i * 54, sy + 121, pm, size=7.0, color=WHITE if i == 1 else SLATE_600, bold=True, align="center")
    c.text(sx + 16, sy + 146, "Subtotal: Rs. 700   Disc: -Rs. 50", size=7.2, color=SLATE_600)
    c.text(sx + 16, sy + 162, "Net Payable: Rs. 650", size=10.2, color=EMERALD_DARK, bold=True)
    # Generate + Digital Receipt Preview
    c.gradient_round_rect(sx + 8, sy + 200, sw - 16, 28, EMERALD_DARK, INDIGO, r=8, angle="horizontal")
    c.text(sx + sw / 2, sy + 209, "Generate Bill", size=8.5, color=WHITE, bold=True, align="center")
    c.round_rect(sx + 8, sy + 236, sw - 16, 74, r=10, fill=EMERALD_LIGHT, stroke=EMERALD, lw=0.8)
    c.text(sx + 16, sy + 244, "BILL GENERATED (LOTTIE)", size=7.0, color=EMERALD_DEEP, bold=True)
    c.text(sx + 16, sy + 258, "INV-CEN-261122-4812", size=8.0, color=SLATE_900, mono=True)
    c.round_rect(sx + 16, sy + 278, sw - 32, 22, r=6, fill=WHITE)
    c.text(sx + sw / 2, sy + 284, "Share Digital Receipt", size=7.5, color=INDIGO, bold=True, align="center")
    c.round_rect(sx + 4, sy + sh - 32, sw - 8, 28, r=8, fill=WHITE, stroke=SLATE_200, lw=0.6)
    for i, nl in enumerate(["Home", "Bill", "Hist", "Prof", "Set"]):
        c.text(sx + 20 + i * 36, sy + sh - 21, nl, size=6.6, color=EMERALD_DARK if i == 1 else SLATE_500, bold=(i == 1), align="center")

    return c


# ==============================================================================
# SLIDE 9: ANIMATION, MOTION DESIGN & INTERACTIVE MICRO-INTERACTIONS
# ==============================================================================
def build_slide_9():
    c = SlideCanvas(transition=("Glitter", 0.8))
    draw_chrome(
        c, 9, 10,
        badge="MOTION & ANIMATION ARCHITECTURE",
        title="Fluid Animations, Lottie Visuals & Micro-Interactions",
        subtitle="60fps Compose transitions, celebratory Lottie feedback & animated presentation choreography",
        accent1=PURPLE, accent2=ROSE
    )

    # Top: 4-Frame Visual Animation Storyboard
    c.text(32, 88, "4-STAGE MOTION STORYBOARD (IN-APP INTERACTION CHOREOGRAPHY)", size=9.2, color=PURPLE, bold=True)
    frames = [
        ("FRAME 01  -  0ms to 1200ms", "Lottie Splash Pulse", INDIGO, INDIGO_LIGHT,
         "Brand emblem scales in with Lottie vector pulse and smooth alpha fade directly into Google Sign-In."),
        ("FRAME 02  -  250ms Spring", "Tab & Dashboard Switch", PURPLE, PURPLE_LIGHT,
         "Single-top Compose navigation transitions cleanly between Home, History, 5-Tab Analytics & Settings."),
        ("FRAME 03  -  60fps Canvas", "Animated Chart Reveal", CYAN, CYAN_LIGHT,
         "Revenue line curves, weekday columns, horizontal leaderboards & payment donuts render crisply."),
        ("FRAME 04  -  Lottie Burst", "Bill Success Celebration", EMERALD_DARK, EMERALD_LIGHT,
         "Animated Lottie checkmark fires upon bill creation alongside instant digital invoice sharing."),
    ]
    fw = 208
    for i, (timing, title, col, bg, desc) in enumerate(frames):
        fx = 32 + i * (fw + 21)
        c.round_rect(fx, 108, fw, 174, r=14, fill=WHITE, stroke=col, lw=1.4, shadow=True)
        c.round_rect(fx + 10, 118, fw - 20, 68, r=10, fill=bg)
        # Mini motion illustration inside each frame
        cx, cy = fx + fw / 2, 152
        if i == 0:
            c.circle(cx, cy, 26, fill=col, alpha=0.15)
            c.circle(cx, cy, 18, fill=col, alpha=0.30)
            c.circle(cx, cy, 11, fill=col)
            c.text(cx, cy - 4, "BP", size=8.5, color=WHITE, bold=True, align="center")
        elif i == 1:
            for k in range(3):
                c.round_rect(fx + 26 + k * 52, 134 + k * 6, 44, 24, r=6, fill=col, alpha=0.35 + k * 0.3)
            c.arrow(fx + 44, 172, fx + 158, 172, color=col, lw=1.8, head=5)
        elif i == 2:
            pts = [(fx + 26 + k * 30, 174 - v) for k, v in enumerate([10, 24, 18, 36, 30, 44])]
            c.polyline(pts, color=col, lw=2.2, fill_area_bottom_y=178, fill_color=col, fill_alpha=0.22)
            for px, py in pts:
                c.circle(px, py, 3, fill=col)
        else:
            c.circle(cx, cy, 24, fill=col, alpha=0.18)
            c.circle(cx, cy, 16, fill=col)
            # Checkmark vector
            c.polyline([(cx - 7, cy), (cx - 2, cy + 5), (cx + 8, cy - 6)], color=WHITE, lw=2.4)
            # Confetti dots
            for dx, dy, cc in [(-32, -16, AMBER), (32, -14, ROSE), (-28, 16, INDIGO), (30, 14, PURPLE)]:
                c.circle(cx + dx, cy + dy, 3.2, fill=cc)

        c.text(fx + 12, 194, timing, size=7.4, color=col, bold=True)
        c.text(fx + 12, 208, title, size=10.5, color=SLATE_900, bold=True)
        c.text_block(fx + 12, 226, desc, max_w=fw - 24, size=8.3, line_h=11.8, color=SLATE_600)
        if i < 3:
            c.arrow(fx + fw + 2, 195, fx + fw + 19, 195, color=PURPLE, lw=1.8, head=5.5)

    # Bottom 3 Motion Pillars
    pillars = [
        ("Lottie Vector Assets", "Lightweight JSON animations (splash_pulse.json & success_check.json) keep APK size lean while delivering crisp retina motion.", INDIGO),
        ("Tactile POS Controls", "Material 3 ripples, -/+ quantity steppers, active FilterChips, and instant form validation make counter billing effortless.", EMERALD_DARK),
        ("Animated Client Formats", "This PDF embeds native PDF 1.7 slide transition animations (/Trans) for fullscreen decks, plus a live animated HTML5 companion file.", ROSE),
    ]
    pw = 288
    for i, (pt, pd, col) in enumerate(pillars):
        px = 32 + i * (pw + 16)
        c.round_rect(px, 304, pw, 120, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
        c.round_rect(px, 304, pw, 6, r=3, fill=col)
        c.text(px + 14, 322, pt, size=11.0, color=col, bold=True)
        c.text_block(px + 14, 344, pd, max_w=pw - 28, size=9.0, line_h=13.5, color=SLATE_600)

    # Tip banner at bottom
    c.gradient_round_rect(32, 440, W - 64, 58, INDIGO_DARK, PURPLE, r=12, angle="horizontal")
    c.pill(48, 459, "PRESENTATION TIP", bg=EMERALD, fg=WHITE, size=7.8, pad_x=9, h=18)
    c.text(172, 452, "Live Animated Deck Included!", size=11.0, color=WHITE, bold=True)
    c.text(172, 470, "Open BillPulse_Client_Overview.pdf in Fullscreen mode for slide transitions, or open BillPulse_Client_Overview_Animated.html in any browser for live SVG animations.", size=8.5, color=INDIGO_LIGHT)
    return c


# ==============================================================================
# SLIDE 10: BILLING-TO-INSIGHT WORKFLOW, QA & DEPLOYMENT READINESS
# ==============================================================================
def build_slide_10():
    c = SlideCanvas(transition=("Dissolve", 0.9))
    draw_chrome(
        c, 10, 10,
        badge="OPERATIONS & LAUNCH READINESS",
        title="Billing-to-Insight Flow & Production Readiness",
        subtitle="From counter checkout to executive reporting -- verified across unit, UI & Firestore security tests",
        accent1=EMERALD_DARK, accent2=CYAN
    )

    # Top Horizontal Operational Flow Chart
    c.round_rect(32, 92, W - 64, 134, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
    c.text(48, 104, "OPERATIONAL DATA FLOW: COUNTER TO EXECUTIVE INSIGHTS", size=9.0, color=INDIGO, bold=True)
    steps = [
        ("1. Catalog", "Pick preset item\nor custom entry", INDIGO),
        ("2. Checkout", "-/+ Qty, discount\n& payment mode", PURPLE),
        ("3. Sync", "Save offline/live\nto Cloud Firestore", CYAN),
        ("4. Receipt", "Lottie confirm &\nshare invoice", EMERALD_DARK),
        ("5. Analytics", "Live 5-tab charts\n& staff rankings", AMBER_DARK),
        ("6. Export", "Daily/Monthly\nCSV + Audit log", ROSE),
    ]
    sw = 128
    for i, (st, sd, col) in enumerate(steps):
        sx = 48 + i * (sw + 19)
        c.round_rect(sx, 128, sw, 82, r=11, fill=BG_LIGHT, stroke=col, lw=1.4)
        c.round_rect(sx, 128, sw, 24, r=8, fill=col)
        c.text(sx + sw / 2, 134, st, size=9.0, color=WHITE, bold=True, align="center")
        c.text_block(sx + 8, 160, sd, max_w=sw - 16, size=8.0, line_h=11.5, color=SLATE_800, align="left")
        if i < 5:
            c.arrow(sx + sw + 2, 169, sx + sw + 17, 169, color=col, lw=1.6, head=4.8)

    # Bottom Left: Quality & Verification Matrix
    c.round_rect(32, 242, 464, 174, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
    c.text(48, 256, "QUALITY ASSURANCE & PLATFORM COMPLIANCE", size=9.2, color=EMERALD_DARK, bold=True)
    qa_rows = [
        ("12-Module Automated Suite", "Unit + Robolectric Compose UI tests cover every screen & validation rule.", EMERALD_DARK),
        ("Zero-Trust Rules Verified", "Firestore Emulator test suite enforces Admin/Worker isolation & anti-spoofing.", INDIGO),
        ("Android API 24 - 36 Safe", "API-safe BiometricPrompt, edge-to-edge WindowInsets & responsive layouts.", PURPLE),
        ("Google Play Compliant", "Minimal least-privilege permissions (Camera & Notifications only).", CYAN),
    ]
    qy = 282
    for qt, qd, col in qa_rows:
        c.circle(56, qy + 6, 4.5, fill=col)
        c.text(68, qy, qt, size=9.5, color=SLATE_900, bold=True)
        c.text(68, qy + 13, qd, size=8.2, color=SLATE_600)
        qy += 32

    # Bottom Right: Deliverables & Next Steps Card
    c.round_rect(512, 242, 416, 174, r=14, fill=WHITE, stroke=SLATE_200, lw=1.0, shadow=True)
    c.text(528, 256, "CLIENT DELIVERABLES PACKAGE", size=9.2, color=INDIGO, bold=True)
    delivs = [
        ("BillPulse-debug.apk", "Installable Android build ready for immediate device testing"),
        ("Cloud Firestore Backend", "Live security rules & 7-collection schema deployed"),
        ("BillPulse_Client_Overview.pdf", "10-page executive overview with flowcharts & UI designs"),
        ("BillPulse_Client_Overview_Animated.html", "Interactive animated browser presentation deck"),
    ]
    dy = 282
    for dn, dd in delivs:
        c.round_rect(528, dy, 384, 28, r=7, fill=INDIGO_SOFT)
        c.text(538, dy + 4, dn, size=8.4, color=INDIGO, bold=True, mono=True)
        c.text(538, dy + 16, dd, size=7.6, color=SLATE_600)
        dy += 33

    # Closing Executive CTA Banner
    c.gradient_round_rect(32, 430, W - 64, 70, INDIGO_DARK, EMERALD_DARK, r=14, angle="horizontal")
    c.image("IM_ICON", 48, 443, 44, 44, clip_r=10)
    c.text(106, 444, "BillPulse  -  Ready for Your Multi-Shop Rollout", size=15.0, color=WHITE, bold=True)
    c.text(106, 468, "Fast Counter Billing  |  Real-Time Branch Analytics  |  Zero-Trust Staff Governance  |  Offline-First Cloud Sync", size=9.0, color=EMERALD_LIGHT)
    c.pill(W - 48, 454, "DEPLOY READY", bg=EMERALD, fg=WHITE, size=8.5, pad_x=12, h=22, align="right")
    return c


# ==============================================================================
# PDF 1.7 BINARY WRITER (with FlateDecode, Axial Shadings, ExtGState, JPEGs, /Trans)
# ==============================================================================
def write_pdf(slides, output_path):
    objects = []

    def add_obj(body_bytes):
        objects.append(body_bytes)
        return len(objects)  # 1-based PDF object number

    # Fonts (Type1 Helvetica, Helvetica-Bold, Courier)
    f1 = add_obj(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
    f2 = add_obj(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
    f3 = add_obj(b"<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Bold /Encoding /WinAnsiEncoding >>")

    # Embed JPEGs as XObject Image streams
    img_map = {}
    for key, path in [("IM_ICON", IMG_ICON), ("IM_HERO", IMG_HERO), ("IM_SHOP", IMG_SHOP)]:
        raw, iw, ih = read_jpeg_info(path)
        header = (
            f"<< /Type /XObject /Subtype /Image /Width {iw} /Height {ih} "
            f"/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length {len(raw)} >>\nstream\n"
        ).encode("ascii")
        img_map[key] = add_obj(header + raw + b"\nendstream")

    # Reserve Pages root object slot
    pages_obj_num = add_obj(b"PLACEHOLDER_PAGES")
    page_obj_nums = []

    for slide in slides:
        # Build shading objects for this slide
        shading_refs = []
        for sh_name, (coords, c1, c2) in slide.shadings.items():
            fn_obj = add_obj(
                f"<< /FunctionType 2 /Domain [0 1] /C0 [{c1[0]:.4f} {c1[1]:.4f} {c1[2]:.4f}] "
                f"/C1 [{c2[0]:.4f} {c2[1]:.4f} {c2[2]:.4f}] /N 1 >>".encode("ascii")
            )
            sh_obj = add_obj(
                f"<< /ShadingType 2 /ColorSpace /DeviceRGB "
                f"/Coords [{coords[0]:.2f} {coords[1]:.2f} {coords[2]:.2f} {coords[3]:.2f}] "
                f"/Function {fn_obj} 0 R /Extend [true true] >>".encode("ascii")
            )
            shading_refs.append(f"/{sh_name} {sh_obj} 0 R")

        # Build ExtGState objects for alpha transparency
        gs_refs = []
        for gs_name, (fa, sa) in slide.extgstates.items():
            gs_obj = add_obj(f"<< /Type /ExtGState /ca {fa:.3f} /CA {sa:.3f} >>".encode("ascii"))
            gs_refs.append(f"/{gs_name} {gs_obj} 0 R")

        # Content stream (FlateDecode compressed)
        content_raw = "\n".join(slide.ops).encode("latin-1")
        compressed = zlib.compress(content_raw, level=6)
        content_obj = add_obj(
            f"<< /Filter /FlateDecode /Length {len(compressed)} >>\nstream\n".encode("ascii")
            + compressed
            + b"\nendstream"
        )

        # Resources dictionary
        xobj_entries = " ".join(f"/{k} {img_map[k]} 0 R" for k in sorted(slide.images_used))
        res_parts = [f"/Font << /F1 {f1} 0 R /F2 {f2} 0 R /F3 {f3} 0 R >>"]
        if xobj_entries:
            res_parts.append(f"/XObject << {xobj_entries} >>")
        if shading_refs:
            res_parts.append(f"/Shading << {' '.join(shading_refs)} >>")
        if gs_refs:
            res_parts.append(f"/ExtGState << {' '.join(gs_refs)} >>")
        res_dict = "<< " + " ".join(res_parts) + " >>"

        # PDF Presentation Transition animation dictionary
        tr_style, tr_dur = slide.transition
        trans_dict = f"<< /Type /Trans /S /{tr_style} /D {tr_dur:.2f} >>"

        page_obj = add_obj(
            f"<< /Type /Page /Parent {pages_obj_num} 0 R "
            f"/MediaBox [0 0 {W:.2f} {H:.2f}] "
            f"/Resources {res_dict} "
            f"/Trans {trans_dict} "
            f"/Contents {content_obj} 0 R >>".encode("ascii")
        )
        page_obj_nums.append(page_obj)

    kids_str = " ".join(f"{n} 0 R" for n in page_obj_nums)
    objects[pages_obj_num - 1] = f"<< /Type /Pages /Kids [{kids_str}] /Count {len(page_obj_nums)} >>".encode("ascii")

    catalog_obj = add_obj(
        f"<< /Type /Catalog /Pages {pages_obj_num} 0 R /PageLayout /SinglePage >>".encode("ascii")
    )
    info_obj = add_obj(
        b"<< /Title (BillPulse - Client Overview & Product Deck) "
        b"/Author (BillPulse Engineering) "
        b"/Subject (Multi-Shop Retail Sales, Billing & Analytics Platform) "
        b"/Creator (BillPulse Executive Deck Engine) >>"
    )

    # Assemble binary PDF with exact byte offsets
    buf = bytearray(b"%PDF-1.7\n%\xe2\xe3\xcf\xd3\n")
    offsets = [0]
    for idx, obj in enumerate(objects, start=1):
        offsets.append(len(buf))
        buf.extend(f"{idx} 0 obj\n".encode("ascii"))
        buf.extend(obj)
        buf.extend(b"\nendobj\n")

    xref_pos = len(buf)
    buf.extend(f"xref\n0 {len(objects) + 1}\n".encode("ascii"))
    buf.extend(b"0000000000 65535 f \n")
    for off in offsets[1:]:
        buf.extend(f"{off:010d} 00000 n \n".encode("ascii"))

    buf.extend(
        f"trailer\n<< /Size {len(objects) + 1} /Root {catalog_obj} 0 R /Info {info_obj} 0 R >>\n"
        f"startxref\n{xref_pos}\n%%EOF\n".encode("ascii")
    )

    with open(output_path, "wb") as f:
        f.write(buf)
    print(f"Generated PDF: {output_path} ({len(buf) / 1024:.1f} KB, {len(slides)} pages)")


# ==============================================================================
# COMPANION LIVE-ANIMATED HTML5 CLIENT PRESENTATION DECK
# ==============================================================================
def write_animated_html(output_path):
    def b64(path):
        return "data:image/jpeg;base64," + base64.b64encode(open(path, "rb").read()).decode("ascii")

    icon_uri = b64(IMG_ICON)
    hero_uri = b64(IMG_HERO)
    shop_uri = b64(IMG_SHOP)

    html = f"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8" />
<meta name="viewport" content="width=device-width, initial-scale=1.0" />
<title>BillPulse - Interactive Animated Client Overview</title>
<style>
  :root {{
    --indigo:#4338CA; --indigo-dark:#1E1B4B; --purple:#7C3AED;
    --emerald:#10B981; --emerald-dark:#059669; --cyan:#06B6D4;
    --amber:#F59E0B; --rose:#E11D48; --bg:#F4F6FB; --ink:#0F172A; --muted:#475569;
  }}
  * {{ box-sizing:border-box; margin:0; padding:0; font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif; }}
  body {{ background:#0B1120; color:var(--ink); min-height:100vh; display:flex; flex-direction:column; align-items:center; justify-content:center; padding:18px; }}
  .deck {{ width:100%; max-width:1120px; aspect-ratio:16/9; background:var(--bg); border-radius:20px; overflow:hidden; position:relative; box-shadow:0 28px 80px rgba(0,0,0,.55); }}
  .slide {{ position:absolute; inset:0; padding:0; opacity:0; pointer-events:none; transform:translateX(36px) scale(.985); transition:all .55s cubic-bezier(.22,1,.36,1); display:flex; flex-direction:column; }}
  .slide.active {{ opacity:1; pointer-events:auto; transform:translateX(0) scale(1); }}
  .hdr {{ background:linear-gradient(120deg,var(--indigo),var(--emerald)); color:#fff; padding:18px 34px; display:flex; justify-content:space-between; align-items:center; }}
  .hdr .badge {{ display:inline-block; background:#fff; color:var(--indigo); font-size:10px; font-weight:800; padding:3px 10px; border-radius:999px; letter-spacing:.6px; margin-bottom:5px; }}
  .hdr h2 {{ font-size:24px; line-height:1.15; }}
  .hdr p {{ font-size:12px; opacity:.9; margin-top:3px; }}
  .brand-chip {{ display:flex; align-items:center; gap:10px; background:rgba(255,255,255,.16); padding:6px 12px; border-radius:12px; backdrop-filter:blur(8px); }}
  .brand-chip img {{ width:32px; height:32px; border-radius:8px; }}
  .body {{ flex:1; padding:22px 34px; overflow:hidden; }}
  .cover {{ background:linear-gradient(135deg,#1E1B4B 0%,#4338CA 55%,#059669 100%); color:#fff; padding:38px 44px; display:grid; grid-template-columns:1.05fr 1fr; gap:30px; align-items:center; height:100%; }}
  .hero-img {{ width:100%; border-radius:18px; box-shadow:0 20px 50px rgba(0,0,0,.35); animation:floatY 4.5s ease-in-out infinite; }}
  .pulse-ring {{ animation:pulse 2.6s ease-in-out infinite; }}
  .grid3 {{ display:grid; grid-template-columns:repeat(3,1fr); gap:14px; }}
  .grid2 {{ display:grid; grid-template-columns:repeat(2,1fr); gap:16px; }}
  .card {{ background:#fff; border:1px solid #E2E8F0; border-radius:14px; padding:16px; box-shadow:0 6px 20px rgba(15,23,42,.05); transition:transform .25s ease, box-shadow .25s ease; }}
  .card:hover {{ transform:translateY(-3px); box-shadow:0 12px 26px rgba(67,56,202,.14); }}
  .card h3 {{ font-size:14px; margin:6px 0 4px; color:var(--ink); }}
  .card p {{ font-size:11.5px; color:var(--muted); line-height:1.45; }}
  .pill {{ display:inline-block; font-size:10px; font-weight:700; padding:3px 9px; border-radius:999px; }}
  .flow-svg {{ width:100%; height:100%; }}
  .flow-dash {{ stroke-dasharray:8 6; animation:dashMove 1.4s linear infinite; }}
  .bar-anim {{ transform-origin:bottom; animation:growUp .9s cubic-bezier(.22,1,.36,1) both; }}
  .controls {{ margin-top:14px; display:flex; align-items:center; gap:12px; color:#E2E8F0; font-size:13px; }}
  .controls button {{ background:#1E293B; color:#fff; border:1px solid #334155; padding:8px 16px; border-radius:10px; cursor:pointer; font-weight:600; transition:background .2s; }}
  .controls button:hover {{ background:var(--indigo); }}
  .dots {{ display:flex; gap:6px; }}
  .dot {{ width:9px; height:9px; border-radius:50%; background:#334155; cursor:pointer; transition:all .25s; }}
  .dot.active {{ width:24px; border-radius:999px; background:var(--emerald); }}
  @keyframes floatY {{ 0%,100%{{transform:translateY(0)}} 50%{{transform:translateY(-8px)}} }}
  @keyframes pulse {{ 0%,100%{{transform:scale(1);opacity:1}} 50%{{transform:scale(1.06);opacity:.9}} }}
  @keyframes dashMove {{ to {{ stroke-dashoffset:-28; }} }}
  @keyframes growUp {{ from {{ transform:scaleY(0); }} to {{ transform:scaleY(1); }} }}
</style>
</head>
<body>
<div class="deck" id="deck">
  <!-- Slide 1: Cover -->
  <section class="slide active">
    <div class="cover">
      <div>
        <div style="display:flex;align-items:center;gap:12px;margin-bottom:18px;">
          <img src="{icon_uri}" class="pulse-ring" style="width:54px;height:54px;border-radius:14px;border:2px solid rgba(255,255,255,.4);" />
          <span class="pill" style="background:var(--emerald);color:#fff;">LIVE ANIMATED CLIENT DECK</span>
        </div>
        <h1 style="font-size:40px;line-height:1.1;margin-bottom:12px;">BillPulse<br/><span style="color:#A7F3D0;">Multi-Shop POS &amp; Analytics</span></h1>
        <p style="font-size:14px;line-height:1.6;color:#E0E7FF;margin-bottom:20px;">Native Kotlin &amp; Jetpack Compose platform uniting branch oversight, offline-first worker billing, zero-trust Firestore security, and 5-tab visual analytics.</p>
        <div style="display:flex;gap:8px;flex-wrap:wrap;">
          <span class="pill" style="background:rgba(255,255,255,.16);color:#fff;">12 Modules</span>
          <span class="pill" style="background:rgba(255,255,255,.16);color:#fff;">Offline-First POS</span>
          <span class="pill" style="background:rgba(255,255,255,.16);color:#fff;">4 Theme Palettes</span>
          <span class="pill" style="background:rgba(255,255,255,.16);color:#fff;">Lottie Motion</span>
        </div>
      </div>
      <div>
        <img src="{hero_uri}" class="hero-img" alt="BillPulse Retail Commerce" />
      </div>
    </div>
  </section>

  <!-- Slide 2: Uses & Benefits -->
  <section class="slide">
    <div class="hdr">
      <div><span class="badge">USES &amp; BUSINESS BENEFITS</span><h2>Real-World Uses &amp; Measurable ROI</h2><p>Designed for multi-branch retail chains, salons, franchises &amp; pop-up counters</p></div>
      <div class="brand-chip"><img src="{icon_uri}" /><strong>BillPulse</strong></div>
    </div>
    <div class="body" style="display:grid;grid-template-columns:270px 1fr;gap:18px;align-items:stretch;">
      <div class="card" style="display:flex;flex-direction:column;gap:10px;">
        <img src="{shop_uri}" style="width:100%;border-radius:10px;" />
        <h3>One Command Hub. Every Shop.</h3>
        <p>Admins govern shops, staff PINs, catalog pricing, and live analytics while Workers bill rapidly inside their isolated branch counter.</p>
      </div>
      <div class="grid3">
        <div class="card" style="border-top:4px solid var(--indigo);"><span class="pill" style="background:#E0E7FF;color:var(--indigo);">OFFLINE-FIRST</span><h3>Zero Billing Downtime</h3><p>Firestore persistent cache saves bills offline and auto-syncs seamlessly when network resumes.</p></div>
        <div class="card" style="border-top:4px solid var(--rose);"><span class="pill" style="background:#FFE4E6;color:var(--rose);">ANTI-FRAUD</span><h3>Zero-Trust Isolation</h3><p>Approved Gmail allowlist, 4-digit TPIN, live photo verification, immutable sales &amp; live kill-switch.</p></div>
        <div class="card" style="border-top:4px solid var(--emerald);"><span class="pill" style="background:#D1FAE5;color:var(--emerald-dark);">SPARK PLAN</span><h3>Zero Server Overhead</h3><p>Smart schema, compressed photos &amp; client CSV exports scale cleanly without paid servers.</p></div>
        <div class="card" style="border-top:4px solid var(--purple);"><span class="pill" style="background:#EDE9FE;color:var(--purple);">5-TAB INSIGHTS</span><h3>Instant Comparisons</h3><p>Compare Trends, Branches, Staff, Catalog &amp; Payments in one tap with interactive charts.</p></div>
        <div class="card" style="border-top:4px solid var(--cyan);"><span class="pill" style="background:#CFFAFE;color:#0E7490;">PAPERLESS</span><h3>Digital Invoice Share</h3><p>Send formatted digital receipts via WhatsApp, SMS or Email immediately after checkout.</p></div>
        <div class="card" style="border-top:4px solid var(--amber);"><span class="pill" style="background:#FEF3C7;color:#B45309;">AUDIT READY</span><h3>Reports &amp; CSV Export</h3><p>Daily, Monthly, Shop, Worker &amp; Payment reports with RFC-4180 CSV export &amp; full audit log.</p></div>
      </div>
    </div>
  </section>

  <!-- Slide 3: Animated Flow Chart -->
  <section class="slide">
    <div class="hdr" style="background:linear-gradient(120deg,#4338CA,#06B6D4);">
      <div><span class="badge">ANIMATED FLOW CHART</span><h2>Role Routing &amp; Billing Flow</h2><p>Live animated data paths from Splash &amp; Auth to Admin Analytics and Worker POS</p></div>
      <div class="brand-chip"><img src="{icon_uri}" /><strong>BillPulse</strong></div>
    </div>
    <div class="body">
      <svg class="flow-svg" viewBox="0 0 1000 420">
        <defs>
          <marker id="arr" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M0,1 L10,5 L0,9 z" fill="#4338CA"/></marker>
          <marker id="arrG" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M0,1 L10,5 L0,9 z" fill="#059669"/></marker>
          <marker id="arrR" viewBox="0 0 10 10" refX="8" refY="5" markerWidth="6" markerHeight="6" orient="auto-start-reverse"><path d="M0,1 L10,5 L0,9 z" fill="#E11D48"/></marker>
        </defs>
        <!-- Row 1 -->
        <rect x="20" y="34" width="150" height="64" rx="14" fill="#4338CA"/><text x="95" y="62" text-anchor="middle" fill="#fff" font-size="13" font-weight="700">Lottie Splash</text><text x="95" y="80" text-anchor="middle" fill="#E0E7FF" font-size="10">Direct launch</text>
        <line x1="170" y1="66" x2="215" y2="66" stroke="#4338CA" stroke-width="3" class="flow-dash" marker-end="url(#arr)"/>
        <rect x="220" y="34" width="175" height="64" rx="14" fill="#fff" stroke="#4338CA" stroke-width="2"/><text x="307" y="62" text-anchor="middle" fill="#0F172A" font-size="13" font-weight="700">Google Sign-In</text><text x="307" y="80" text-anchor="middle" fill="#475569" font-size="10">Terms + Biometric</text>
        <line x1="395" y1="66" x2="445" y2="66" stroke="#4338CA" stroke-width="3" class="flow-dash" marker-end="url(#arr)"/>
        <polygon points="535,20 620,66 535,112 450,66" fill="#FEF3C7" stroke="#D97706" stroke-width="2.5"/><text x="535" y="63" text-anchor="middle" fill="#0F172A" font-size="12" font-weight="700">Authorized?</text><text x="535" y="79" text-anchor="middle" fill="#B45309" font-size="10">Admin / Worker</text>
        <line x1="620" y1="66" x2="725" y2="66" stroke="#E11D48" stroke-width="3" class="flow-dash" marker-end="url(#arrR)"/>
        <text x="670" y="55" text-anchor="middle" fill="#E11D48" font-size="11" font-weight="700">NO</text>
        <rect x="730" y="34" width="230" height="64" rx="14" fill="#E11D48"/><text x="845" y="62" text-anchor="middle" fill="#fff" font-size="14" font-weight="700">LOGIN DENIED</text><text x="845" y="80" text-anchor="middle" fill="#FFE4E6" font-size="10">Immediate sign-out</text>

        <!-- Admin Branch -->
        <path d="M500,98 L500,145 L240,145 L240,185" fill="none" stroke="#7C3AED" stroke-width="3" class="flow-dash" marker-end="url(#arr)"/>
        <rect x="30" y="190" width="430" height="195" rx="16" fill="#EDE9FE" stroke="#7C3AED" stroke-width="2"/>
        <text x="50" y="218" fill="#7C3AED" font-size="13" font-weight="800">ADMIN COMMAND PORTAL</text>
        <rect x="50" y="234" width="180" height="58" rx="10" fill="#7C3AED"/><text x="140" y="260" text-anchor="middle" fill="#fff" font-size="12" font-weight="700">Admin Home &amp; KPIs</text><text x="140" y="277" text-anchor="middle" fill="#EDE9FE" font-size="10">Revenue Pulse + 6 Hub Tiles</text>
        <rect x="255" y="234" width="185" height="58" rx="10" fill="#fff" stroke="#7C3AED" stroke-width="1.5"/><text x="347" y="260" text-anchor="middle" fill="#0F172A" font-size="12" font-weight="700">5-Tab Analytics &amp; CSV</text><text x="347" y="277" text-anchor="middle" fill="#475569" font-size="10">Trends, Branches, Staff, Pay</text>
        <rect x="50" y="310" width="390" height="54" rx="10" fill="#fff" stroke="#7C3AED" stroke-width="1.5"/><text x="245" y="335" text-anchor="middle" fill="#7C3AED" font-size="11.5" font-weight="700">Shops  |  Workers + TPIN  |  Catalog  |  Kill-Switch  |  Audit Logs</text><text x="245" y="352" text-anchor="middle" fill="#475569" font-size="10">Live revocation &amp; daily cloud backup governance</text>

        <!-- Worker Branch -->
        <path d="M570,98 L570,145 L740,145 L740,185" fill="none" stroke="#059669" stroke-width="3" class="flow-dash" marker-end="url(#arrG)"/>
        <rect x="515" y="190" width="455" height="195" rx="16" fill="#D1FAE5" stroke="#059669" stroke-width="2"/>
        <text x="535" y="218" fill="#059669" font-size="13" font-weight="800">WORKER SHOP-ISOLATED PORTAL</text>
        <rect x="535" y="234" width="195" height="58" rx="10" fill="#059669"/><text x="632" y="260" text-anchor="middle" fill="#fff" font-size="12" font-weight="700">1st-Login TPIN + Photo</text><text x="632" y="277" text-anchor="middle" fill="#D1FAE5" font-size="10">Live camera verification</text>
        <line x1="730" y1="263" x2="758" y2="263" stroke="#059669" stroke-width="3" class="flow-dash" marker-end="url(#arrG)"/>
        <rect x="762" y="234" width="188" height="58" rx="10" fill="#fff" stroke="#059669" stroke-width="1.5"/><text x="856" y="260" text-anchor="middle" fill="#0F172A" font-size="12" font-weight="700">Fast POS New Bill</text><text x="856" y="277" text-anchor="middle" fill="#475569" font-size="10">-/+ Qty, Discount, Offline</text>
        <rect x="535" y="310" width="415" height="54" rx="10" fill="#fff" stroke="#059669" stroke-width="1.5"/><text x="742" y="335" text-anchor="middle" fill="#059669" font-size="11.5" font-weight="700">Lottie Bill Confirmation  ->  Share Digital Receipt  ->  Shop History</text><text x="742" y="352" text-anchor="middle" fill="#475569" font-size="10">Auto-syncs to Admin dashboard &amp; analytics in real time</text>
      </svg>
    </div>
  </section>

  <!-- Slide 4: Architecture, Palettes & Animated Charts -->
  <section class="slide">
    <div class="hdr" style="background:linear-gradient(120deg,#7C3AED,#E11D48);">
      <div><span class="badge">DESIGN SYSTEM &amp; ANALYTICS</span><h2>4 Theme Palettes, 12 Modules &amp; Live Charts</h2><p>Adaptive Material 3 architecture with smooth animated visualizations</p></div>
      <div class="brand-chip"><img src="{icon_uri}" /><strong>BillPulse</strong></div>
    </div>
    <div class="body grid2">
      <div class="card">
        <span class="pill" style="background:#EDE9FE;color:var(--purple);">4 THEME PALETTES + DARK MODE</span>
        <div style="display:grid;grid-template-columns:1fr 1fr;gap:10px;margin-top:12px;">
          <div style="background:linear-gradient(120deg,#4338CA,#10B981);color:#fff;padding:14px;border-radius:12px;"><strong>Indigo Pulse</strong><br/><span style="font-size:11px;opacity:.9">#4338CA -> #10B981</span></div>
          <div style="background:linear-gradient(120deg,#059669,#4338CA);color:#fff;padding:14px;border-radius:12px;"><strong>Emerald Mint</strong><br/><span style="font-size:11px;opacity:.9">#059669 -> #4338CA</span></div>
          <div style="background:linear-gradient(120deg,#7C3AED,#10B981);color:#fff;padding:14px;border-radius:12px;"><strong>Royal Purple</strong><br/><span style="font-size:11px;opacity:.9">#7C3AED -> #10B981</span></div>
          <div style="background:linear-gradient(120deg,#0B1120,#064E3B);color:#fff;padding:14px;border-radius:12px;"><strong>Dark Slate</strong><br/><span style="font-size:11px;opacity:.9">#0B1120 -> #064E3B</span></div>
        </div>
        <h3 style="margin-top:16px;">Clean 4-Layer MVVM Structure</h3>
        <p style="margin-top:4px;">Jetpack Compose UI -> StateFlow ViewModels -> Offline-First BillPulseRepository -> Zero-Trust Cloud Firestore (7 Collections) &amp; App Check.</p>
      </div>
      <div class="card">
        <span class="pill" style="background:#CFFAFE;color:#0E7490;">ANIMATED ANALYTICS PREVIEW</span>
        <h3 style="margin-top:8px;">5 Comparison Tabs: Trends, Branches, Staff, Catalog, Payments</h3>
        <svg viewBox="0 0 420 205" style="width:100%;margin-top:8px;">
          <rect x="20" y="110" width="38" height="75" rx="8" fill="#818CF8" class="bar-anim" style="animation-delay:.1s"/>
          <rect x="74" y="85" width="38" height="100" rx="8" fill="#4338CA" class="bar-anim" style="animation-delay:.2s"/>
          <rect x="128" y="98" width="38" height="87" rx="8" fill="#7C3AED" class="bar-anim" style="animation-delay:.3s"/>
          <rect x="182" y="55" width="38" height="130" rx="8" fill="#06B6D4" class="bar-anim" style="animation-delay:.4s"/>
          <rect x="236" y="34" width="38" height="151" rx="8" fill="#10B981" class="bar-anim" style="animation-delay:.5s"/>
          <rect x="290" y="62" width="38" height="123" rx="8" fill="#F59E0B" class="bar-anim" style="animation-delay:.6s"/>
          <rect x="344" y="45" width="38" height="140" rx="8" fill="#E11D48" class="bar-anim" style="animation-delay:.7s"/>
          <text x="39" y="200" text-anchor="middle" font-size="11" fill="#64748B">Mon</text>
          <text x="93" y="200" text-anchor="middle" font-size="11" fill="#64748B">Tue</text>
          <text x="147" y="200" text-anchor="middle" font-size="11" fill="#64748B">Wed</text>
          <text x="201" y="200" text-anchor="middle" font-size="11" fill="#64748B">Thu</text>
          <text x="255" y="200" text-anchor="middle" font-size="11" fill="#059669" font-weight="700">Fri</text>
          <text x="309" y="200" text-anchor="middle" font-size="11" fill="#64748B">Sat</text>
          <text x="363" y="200" text-anchor="middle" font-size="11" fill="#64748B">Sun</text>
        </svg>
        <p>Includes Timeframe Filters (7D / 30D / Month / All), Branch Selector, Discount Impact &amp; Payment Mode Donut charts.</p>
      </div>
    </div>
  </section>
</div>
<div class="controls">
  <button onclick="go(-1)">&larr; Previous</button>
  <div class="dots" id="dots"></div>
  <button onclick="go(1)">Next &rarr;</button>
  <button onclick="toggleAuto()" id="autoBtn">Auto-Play</button>
</div>
<script>
  const slides = [...document.querySelectorAll('.slide')];
  const dotsEl = document.getElementById('dots');
  let cur = 0, timer = null;
  slides.forEach((_, i) => {{
    const d = document.createElement('div');
    d.className = 'dot' + (i === 0 ? ' active' : '');
    d.onclick = () => show(i);
    dotsEl.appendChild(d);
  }});
  function show(i) {{
    cur = (i + slides.length) % slides.length;
    slides.forEach((s, idx) => s.classList.toggle('active', idx === cur));
    [...dotsEl.children].forEach((d, idx) => d.classList.toggle('active', idx === cur));
  }}
  function go(delta) {{ show(cur + delta); }}
  function toggleAuto() {{
    if (timer) {{ clearInterval(timer); timer = null; document.getElementById('autoBtn').textContent = 'Auto-Play'; }}
    else {{ timer = setInterval(() => go(1), 5000); document.getElementById('autoBtn').textContent = 'Pause'; }}
  }}
  document.addEventListener('keydown', e => {{
    if (e.key === 'ArrowRight' || e.key === ' ') go(1);
    if (e.key === 'ArrowLeft') go(-1);
  }});
</script>
</body>
</html>
"""
    with open(output_path, "w", encoding="utf-8") as f:
        f.write(html)
    print(f"Generated Animated HTML Deck: {output_path} ({len(html) / 1024:.1f} KB)")


def main():
    slides = [
        build_slide_1(),
        build_slide_2(),
        build_slide_3(),
        build_slide_4(),
        build_slide_5(),
        build_slide_6(),
        build_slide_7(),
        build_slide_8(),
        build_slide_9(),
        build_slide_10(),
    ]
    write_pdf(slides, PDF_OUT)
    write_animated_html(HTML_OUT)


if __name__ == "__main__":
    main()
