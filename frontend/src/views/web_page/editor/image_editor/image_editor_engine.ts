/**
 * Image Editor Drawing Engine — 图片编辑器的完整绘制引擎（原 WCP Doodle Engine 移植版）
 *
 * 架构说明：
 *  - 采用纯 Canvas 2D + 面向对象模型
 *  - 所有绘制元素均为 Shape 子类，支持序列化（toJSON / fromJSON）
 *  - 撤销/重做基于快照模式（保存 shape 数组）
 *  - 选择/变换基于命中检测 + 拖拽句柄
 *  - 缩放/平移基于 2D 变换矩阵
 */

// ============================================================
// 1. 颜色与工具常量
// ============================================================

export const TOOL_NAMES = {
  PEN: 'pen' as const,
  MARKER: 'marker' as const,
  BRUSH: 'brush' as const,
  ERASER: 'eraser' as const,
  LINE: 'line' as const,
  ARROW: 'arrow' as const,
  RECT: 'rect' as const,
  ROUND_RECT: 'roundRect' as const,
  ELLIPSE: 'ellipse' as const,
  TEXT: 'text' as const,
  SELECT: 'select' as const,
  PAN: 'pan' as const,
  IMAGE: 'image' as const,
  MOSAIC: 'mosaic' as const,
};

export type ToolName = (typeof TOOL_NAMES)[keyof typeof TOOL_NAMES];

export const DEFAULT_COLORS = [
  '#000000', '#333333', '#666666', '#999999', '#CCCCCC',
  '#FF0000', '#FF5722', '#FF9800', '#FFC107', '#FFEB3B',
  '#4CAF50', '#009688', '#2196F3', '#3F51B5', '#9C27B0',
  '#E91E63', '#F48FB1', '#CE93D8', '#90CAF9', '#A5D6A7',
];

export const BRUSH_SIZES = [1, 2, 4, 6, 8, 12, 16, 24, 32, 48];

export const BACKGROUND_TEMPLATES = {
  blank: '空白',
  grid: '网格',
  dot: '点阵',
  lined: '横线',
  cross: '十字网格',
  graph: '方格纸',
  music: '五线谱',
};

export type BackgroundType = keyof typeof BACKGROUND_TEMPLATES;

// ============================================================
// 2. 基础类型定义
// ============================================================

export interface Point {
  x: number;
  y: number;
}

export interface BoundingBox {
  x: number;
  y: number;
  width: number;
  height: number;
}

export interface ShapeStyle {
  strokeColor: string;
  fillColor: string;
  strokeWidth: number;
  opacity: number;
  dash: number[];
}

export interface ShapeJSON {
  type: string;
  style: ShapeStyle;
  data: Record<string, unknown>;
  zIndex: number;
  visible: boolean;
  locked: boolean;
}

// ============================================================
// 3. 基础形状类
// ============================================================

/**
 * 根据句柄拖拽计算新的 BoundingBox。
 * @param orig 原始 BB
 * @param startPt 拖拽起点（逻辑坐标）
 * @param curPt 当前光标位置（逻辑坐标）
 * @param handle 句柄标识：nw/n/ne/e/se/s/sw/w
 * @param keepRatio 是否保持宽高比（Shift 键）
 */
function computeResizedBox(orig: BoundingBox, startPt: Point, curPt: Point, handle: string | null, keepRatio: boolean): BoundingBox {
  const dx = curPt.x - startPt.x;
  const dy = curPt.y - startPt.y;
  let x = orig.x, y = orig.y, w = orig.width, h = orig.height;

  switch (handle) {
    case 'nw': x += dx; y += dy; w -= dx; h -= dy; break;
    case 'n': y += dy; h -= dy; break;
    case 'ne': y += dy; w += dx; h -= dy; break;
    case 'e': w += dx; break;
    case 'se': w += dx; h += dy; break;
    case 's': h += dy; break;
    case 'sw': x += dx; w -= dx; h += dy; break;
    case 'w': x += dx; w -= dx; break;
  }

  // 处理翻转（宽高变成负数）
  if (w < 0) { x += w; w = -w; }
  if (h < 0) { y += h; h = -h; }

  // 最小尺寸限制
  const MIN = 4;
  if (w < MIN) w = MIN;
  if (h < MIN) h = MIN;

  // 保持宽高比：按原始比例调整
  if (keepRatio && orig.width > 0 && orig.height > 0) {
    const ratio = orig.width / orig.height;
    // 以较大变化的边为主
    if (w / orig.width > h / orig.height) {
      const nh = w / ratio;
      // 保持对角固定
      if (handle && handle.includes('n')) y = orig.y + orig.height - nh;
      h = nh;
    } else {
      const nw = h * ratio;
      if (handle && handle.includes('w')) x = orig.x + orig.width - nw;
      w = nw;
    }
  }

  return { x, y, width: w, height: h };
}

export abstract class Shape {
  style: ShapeStyle = {
    strokeColor: '#000000',
    fillColor: 'transparent',
    strokeWidth: 2,
    opacity: 1,
    dash: [],
  };
  zIndex = 0;
  visible = true;
  locked = false;
  selected = false;

  abstract get type(): string;
  abstract getBoundingBox(): BoundingBox;
  abstract containsPoint(pt: Point, zoom: number): boolean;
  abstract draw(ctx: CanvasRenderingContext2D): void;
  abstract toJSON(): ShapeJSON;
  abstract translate(dx: number, dy: number): void;
  abstract clone(): Shape;

  /**
   * 根据一个新的目标 BoundingBox 调整自身几何。
   * @param newBox 目标 BB
   * @param originalBox resize 起始时的 BB
   * @param originalData resize 起始时的几何快照（来自 toJSON().data）；无则回退到 this 当前值
   */
  resizeToBox(newBox: BoundingBox, originalBox: BoundingBox, originalData?: Record<string, unknown>) {
    const sx = originalBox.width === 0 ? 1 : newBox.width / originalBox.width;
    const sy = originalBox.height === 0 ? 1 : newBox.height / originalBox.height;
    this.applyTransform(originalBox.x, originalBox.y, newBox.x, newBox.y, sx, sy, originalData);
  }

  /**
   * 应用平移+缩放变换。基于 (ox, oy) 起点、(nx, ny) 新起点和缩放比 (sx, sy) 重新映射几何。
   * 子类必须覆写以支持 resize。当传入 originalData 时，应基于它计算，避免累积误差。
   */
  protected applyTransform(_ox: number, _oy: number, _nx: number, _ny: number, _sx: number, _sy: number, _orig?: Record<string, unknown>): void {
    // 默认无操作
  }

  /** 绘制选中边框（句柄） */
  drawSelectionHandles(ctx: CanvasRenderingContext2D, zoom: number) {
    if (!this.selected) return;
    const bb = this.getBoundingBox();
    const handleSize = 8 / zoom;
    ctx.save();
    ctx.strokeStyle = '#1a73e8';
    ctx.lineWidth = 1.5 / zoom;
    ctx.setLineDash([4 / zoom, 4 / zoom]);
    ctx.strokeRect(bb.x, bb.y, bb.width, bb.height);
    ctx.setLineDash([]);

    // 八个控制点
    const handles = [
      { x: bb.x, y: bb.y },
      { x: bb.x + bb.width / 2, y: bb.y },
      { x: bb.x + bb.width, y: bb.y },
      { x: bb.x + bb.width, y: bb.y + bb.height / 2 },
      { x: bb.x + bb.width, y: bb.y + bb.height },
      { x: bb.x + bb.width / 2, y: bb.y + bb.height },
      { x: bb.x, y: bb.y + bb.height },
      { x: bb.x, y: bb.y + bb.height / 2 },
    ];
    ctx.fillStyle = '#ffffff';
    for (const h of handles) {
      ctx.fillRect(h.x - handleSize / 2, h.y - handleSize / 2, handleSize, handleSize);
      ctx.strokeRect(h.x - handleSize / 2, h.y - handleSize / 2, handleSize, handleSize);
    }
    ctx.restore();
  }

  /** 判断点是否在某个缩放句柄上（用于 resize） */
  hitTestHandle(pt: Point, zoom: number): string | null {
    if (!this.selected) return null;
    const bb = this.getBoundingBox();
    const hs = 10 / zoom;
    const half = hs / 2;
    // 返回句柄位置标识
    const handles: Record<string, Point> = {
      nw: { x: bb.x, y: bb.y },
      n: { x: bb.x + bb.width / 2, y: bb.y },
      ne: { x: bb.x + bb.width, y: bb.y },
      e: { x: bb.x + bb.width, y: bb.y + bb.height / 2 },
      se: { x: bb.x + bb.width, y: bb.y + bb.height },
      s: { x: bb.x + bb.width / 2, y: bb.y + bb.height },
      sw: { x: bb.x, y: bb.y + bb.height },
      w: { x: bb.x, y: bb.y + bb.height / 2 },
    };
    for (const [key, pos] of Object.entries(handles)) {
      if (Math.abs(pt.x - pos.x) <= half && Math.abs(pt.y - pos.y) <= half) return key;
    }
    return null;
  }
}

// ============================================================
// 4. 自由画笔（贝塞尔曲线平滑）
// ============================================================

export class FreehandShape extends Shape {
  points: Point[] = [];
  // 简化后的点（用于贝塞尔绘制）
  simplified: Point[][] = [];

  get type() { return 'freehand'; }

  constructor(points?: Point[]) {
    super();
    if (points) this.points = points;
  }

  addPoint(pt: Point) {
    this.points.push(pt);
  }

  getBoundingBox(): BoundingBox {
    if (this.points.length === 0) return { x: 0, y: 0, width: 0, height: 0 };
    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    for (const p of this.points) {
      if (p.x < minX) minX = p.x;
      if (p.y < minY) minY = p.y;
      if (p.x > maxX) maxX = p.x;
      if (p.y > maxY) maxY = p.y;
    }
    const sw = this.style.strokeWidth;
    return { x: minX - sw, y: minY - sw, width: maxX - minX + sw * 2, height: maxY - minY + sw * 2 };
  }

  containsPoint(pt: Point, zoom: number): boolean {
    const threshold = Math.max(8 / zoom, this.style.strokeWidth / 2 + 2);
    for (let i = 1; i < this.points.length; i++) {
      const a = this.points[i - 1], b = this.points[i];
      const dist = this.distToSegment(pt, a, b);
      if (dist <= threshold) return true;
    }
    return false;
  }

  private distToSegment(p: Point, a: Point, b: Point): number {
    const dx = b.x - a.x, dy = b.y - a.y;
    const lenSq = dx * dx + dy * dy;
    if (lenSq === 0) return Math.hypot(p.x - a.x, p.y - a.y);
    let t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq;
    t = Math.max(0, Math.min(1, t));
    return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy));
  }

  draw(ctx: CanvasRenderingContext2D) {
    ctx.save();
    ctx.globalAlpha = this.style.opacity;
    ctx.strokeStyle = this.style.strokeColor;
    ctx.lineWidth = this.style.strokeWidth;
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.setLineDash(this.style.dash);

    this.drawSmoothPath(ctx, this.points);
    ctx.restore();
  }

  /** 绘制贝塞尔平滑曲线 */
  private drawSmoothPath(ctx: CanvasRenderingContext2D, pts: Point[]) {
    if (pts.length < 2) {
      if (pts.length === 1) {
        ctx.beginPath();
        ctx.arc(pts[0].x, pts[0].y, ctx.lineWidth / 2, 0, Math.PI * 2);
        ctx.fillStyle = ctx.strokeStyle;
        ctx.fill();
      }
      return;
    }
    ctx.beginPath();
    ctx.moveTo(pts[0].x, pts[0].y);
    for (let i = 1; i < pts.length - 1; i++) {
      const cx = (pts[i].x + pts[i + 1].x) / 2;
      const cy = (pts[i].y + pts[i + 1].y) / 2;
      ctx.quadraticCurveTo(pts[i].x, pts[i].y, cx, cy);
    }
    ctx.lineTo(pts[pts.length - 1].x, pts[pts.length - 1].y);
    ctx.stroke();
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: { points: this.points.map(p => ({ x: Math.round(p.x), y: Math.round(p.y) })) },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): FreehandShape {
    const s = new FreehandShape(json.data.points as Point[]);
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) {
    this.points.forEach(p => { p.x += dx; p.y += dy; });
  }

  protected applyTransform(ox: number, oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const origPoints = (orig?.points as Point[]) || this.points.map(p => ({ ...p }));
    this.points = origPoints.map(p => ({
      x: nx + (p.x - ox) * sx,
      y: ny + (p.y - oy) * sy,
    }));
  }

  clone(): FreehandShape {
    const s = new FreehandShape(this.points.map(p => ({ ...p })));
    s.style = { ...this.style };
    s.zIndex = this.zIndex;
    s.visible = this.visible;
    s.locked = this.locked;
    return s;
  }
}

// ============================================================
// 5. 直线 / 箭头
// ============================================================

export class LineShape extends Shape {
  x1 = 0; y1 = 0; x2 = 0; y2 = 0;
  isArrow = false;
  arrowStyle: 'single' | 'both' = 'single';

  get type() { return 'line'; }

  getBoundingBox(): BoundingBox {
    const sw = this.style.strokeWidth;
    const minX = Math.min(this.x1, this.x2) - sw;
    const minY = Math.min(this.y1, this.y2) - sw;
    return {
      x: minX, y: minY,
      width: Math.abs(this.x2 - this.x1) + sw * 2,
      height: Math.abs(this.y2 - this.y1) + sw * 2,
    };
  }

  containsPoint(pt: Point, zoom: number): boolean {
    const threshold = Math.max(6 / zoom, this.style.strokeWidth / 2 + 2);
    const a = { x: this.x1, y: this.y1 }, b = { x: this.x2, y: this.y2 };
    return this.distToSegment(pt, a, b) <= threshold;
  }

  private distToSegment(p: Point, a: Point, b: Point): number {
    const dx = b.x - a.x, dy = b.y - a.y;
    const lenSq = dx * dx + dy * dy;
    if (lenSq === 0) return Math.hypot(p.x - a.x, p.y - a.y);
    let t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq;
    t = Math.max(0, Math.min(1, t));
    return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy));
  }

  draw(ctx: CanvasRenderingContext2D) {
    ctx.save();
    ctx.globalAlpha = this.style.opacity;
    ctx.strokeStyle = this.style.strokeColor;
    ctx.lineWidth = this.style.strokeWidth;
    ctx.lineCap = this.isArrow ? 'butt' : 'round'; // 箭头模式用平头，避免圆帽穿出箭头
    ctx.setLineDash(this.style.dash);

    if (this.isArrow) {
      // 缩短线段，让终点停在箭头底部，避免线尾穿出箭头
      const angle = Math.atan2(this.y2 - this.y1, this.x2 - this.x1);
      const headLen = Math.max(10, this.style.strokeWidth * 3.5);
      // 底部内缩距离 = 0.85 * headLen（留一点点重叠，让箭头三角与线连接更平滑）
      const shrink = headLen * 0.85;
      const endX = this.x2 - shrink * Math.cos(angle);
      const endY = this.y2 - shrink * Math.sin(angle);
      // 起点也缩：双向箭头场景
      let startX = this.x1, startY = this.y1;
      if (this.arrowStyle === 'both') {
        startX = this.x1 + shrink * Math.cos(angle);
        startY = this.y1 + shrink * Math.sin(angle);
      }
      ctx.beginPath();
      ctx.moveTo(startX, startY);
      ctx.lineTo(endX, endY);
      ctx.stroke();

      // 画箭头（三角形尖端顶到 x2/y2）
      this.drawArrowhead(ctx, this.x2, this.y2, angle, headLen);
      if (this.arrowStyle === 'both') {
        this.drawArrowhead(ctx, this.x1, this.y1, angle + Math.PI, headLen);
      }
    } else {
      ctx.beginPath();
      ctx.moveTo(this.x1, this.y1);
      ctx.lineTo(this.x2, this.y2);
      ctx.stroke();
    }
    ctx.restore();
  }

  private drawArrowhead(ctx: CanvasRenderingContext2D, x: number, y: number, angle: number, len: number) {
    // 箭头张角调整为 0.5rad（约 28°），视觉更秀气
    const spread = 0.5;
    ctx.fillStyle = this.style.strokeColor;
    ctx.strokeStyle = this.style.strokeColor;
    ctx.lineWidth = 1;
    ctx.setLineDash([]);
    ctx.beginPath();
    ctx.moveTo(x, y);
    ctx.lineTo(x - len * Math.cos(angle - spread), y - len * Math.sin(angle - spread));
    ctx.lineTo(x - len * Math.cos(angle + spread), y - len * Math.sin(angle + spread));
    ctx.closePath();
    ctx.fill();
    ctx.stroke(); // 描边一次，掩盖三角与线连接处的锯齿
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: { x1: this.x1, y1: this.y1, x2: this.x2, y2: this.y2, isArrow: this.isArrow, arrowStyle: this.arrowStyle },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): LineShape {
    const d = json.data as Record<string, unknown>;
    const s = new LineShape();
    s.x1 = d.x1 as number; s.y1 = d.y1 as number;
    s.x2 = d.x2 as number; s.y2 = d.y2 as number;
    s.isArrow = d.isArrow as boolean || false;
    s.arrowStyle = (d.arrowStyle as 'single' | 'both') || 'single';
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) { this.x1 += dx; this.y1 += dy; this.x2 += dx; this.y2 += dy; }

  protected applyTransform(ox: number, oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const ox1 = (orig?.x1 as number) ?? this.x1;
    const oy1 = (orig?.y1 as number) ?? this.y1;
    const ox2 = (orig?.x2 as number) ?? this.x2;
    const oy2 = (orig?.y2 as number) ?? this.y2;
    this.x1 = nx + (ox1 - ox) * sx;
    this.y1 = ny + (oy1 - oy) * sy;
    this.x2 = nx + (ox2 - ox) * sx;
    this.y2 = ny + (oy2 - oy) * sy;
  }

  clone(): LineShape {
    const s = new LineShape();
    Object.assign(s, this, { style: { ...this.style } });
    return s;
  }
}

// ============================================================
// 6. 矩形（支持圆角）
// ============================================================

export class RectShape extends Shape {
  x = 0; y = 0; width = 0; height = 0;
  radius = 0; // 圆角半径

  get type() { return 'rect'; }

  getBoundingBox(): BoundingBox {
    const sw = this.style.strokeWidth;
    return { x: this.x - sw, y: this.y - sw, width: this.width + sw * 2, height: this.height + sw * 2 };
  }

  containsPoint(pt: Point, zoom: number): boolean {
    const threshold = Math.max(6 / zoom, this.style.strokeWidth / 2 + 2);
    // 填充区域检测
    if (this.style.fillColor !== 'transparent' && this.style.fillColor !== '') {
      if (pt.x >= this.x && pt.x <= this.x + this.width && pt.y >= this.y && pt.y <= this.y + this.height) return true;
    }
    // 边框检测
    const tl = { x: this.x, y: this.y }, tr = { x: this.x + this.width, y: this.y };
    const bl = { x: this.x, y: this.y + this.height }, br = { x: this.x + this.width, y: this.y + this.height };
    const pts = [tl, tr, br, bl, tl];
    for (let i = 1; i < pts.length; i++) {
      if (this.distToSegment(pt, pts[i - 1], pts[i]) <= threshold) return true;
    }
    return false;
  }

  private distToSegment(p: Point, a: Point, b: Point): number {
    const dx = b.x - a.x, dy = b.y - a.y;
    const lenSq = dx * dx + dy * dy;
    if (lenSq === 0) return Math.hypot(p.x - a.x, p.y - a.y);
    let t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq;
    t = Math.max(0, Math.min(1, t));
    return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy));
  }

  draw(ctx: CanvasRenderingContext2D) {
    ctx.save();
    ctx.globalAlpha = this.style.opacity;
    if (this.radius > 0) {
      this.roundRect(ctx, this.x, this.y, this.width, this.height, this.radius);
    } else {
      ctx.beginPath();
      ctx.rect(this.x, this.y, this.width, this.height);
    }
    if (this.style.fillColor && this.style.fillColor !== 'transparent') {
      ctx.fillStyle = this.style.fillColor;
      ctx.fill();
    }
    ctx.strokeStyle = this.style.strokeColor;
    ctx.lineWidth = this.style.strokeWidth;
    ctx.setLineDash(this.style.dash);
    ctx.stroke();
    ctx.restore();
  }

  private roundRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
    r = Math.min(r, w / 2, h / 2);
    ctx.beginPath();
    ctx.moveTo(x + r, y);
    ctx.lineTo(x + w - r, y);
    ctx.quadraticCurveTo(x + w, y, x + w, y + r);
    ctx.lineTo(x + w, y + h - r);
    ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
    ctx.lineTo(x + r, y + h);
    ctx.quadraticCurveTo(x, y + h, x, y + h - r);
    ctx.lineTo(x, y + r);
    ctx.quadraticCurveTo(x, y, x + r, y);
    ctx.closePath();
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: { x: this.x, y: this.y, width: this.width, height: this.height, radius: this.radius },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): RectShape {
    const d = json.data as Record<string, unknown>;
    const s = new RectShape();
    s.x = d.x as number; s.y = d.y as number;
    s.width = d.width as number; s.height = d.height as number;
    s.radius = d.radius as number || 0;
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) { this.x += dx; this.y += dy; }

  resize(dx: number, dy: number, handle: string) {
    // 根据句柄调整矩形
    switch (handle) {
      case 'nw': this.x += dx; this.y += dy; this.width -= dx; this.height -= dy; break;
      case 'n': this.y += dy; this.height -= dy; break;
      case 'ne': this.y += dy; this.width += dx; this.height -= dy; break;
      case 'e': this.width += dx; break;
      case 'se': this.width += dx; this.height += dy; break;
      case 's': this.height += dy; break;
      case 'sw': this.x += dx; this.width -= dx; this.height += dy; break;
      case 'w': this.x += dx; this.width -= dx; break;
    }
    if (this.width < 0) { this.x += this.width; this.width = Math.abs(this.width); }
    if (this.height < 0) { this.y += this.height; this.height = Math.abs(this.height); }
  }

  protected applyTransform(ox: number, oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const oX = (orig?.x as number) ?? this.x;
    const oY = (orig?.y as number) ?? this.y;
    const oW = (orig?.width as number) ?? this.width;
    const oH = (orig?.height as number) ?? this.height;
    const sw = this.style.strokeWidth;
    // originalBox 是包含 stroke padding 的（BB.x = shape.x - sw），因此 ox = shape.x - sw
    // 拆解：shape.x = ox + sw，缩放后的形状 x 需回到新 BB 的 shape.x = nx + sw
    // 一般缩放：新 shape.x = (nx+sw) + (oX - (ox+sw)) * sx = nx + sw + (oX - ox - sw) * sx
    this.x = nx + sw + (oX - ox - sw) * sx;
    this.y = ny + sw + (oY - oy - sw) * sy;
    this.width = oW * sx;
    this.height = oH * sy;
  }

  clone(): RectShape {
    const s = new RectShape();
    Object.assign(s, this, { style: { ...this.style } });
    return s;
  }
}

// ============================================================
// 7. 椭圆
// ============================================================

export class EllipseShape extends Shape {
  x = 0; y = 0; width = 0; height = 0;

  get type() { return 'ellipse'; }

  get cx() { return this.x + this.width / 2; }
  get cy() { return this.y + this.height / 2; }
  get rx() { return Math.abs(this.width) / 2; }
  get ry() { return Math.abs(this.height) / 2; }

  getBoundingBox(): BoundingBox {
    const sw = this.style.strokeWidth;
    return { x: this.x - sw, y: this.y - sw, width: this.width + sw * 2, height: this.height + sw * 2 };
  }

  containsPoint(pt: Point, _zoom: number): boolean {
    // 椭圆命中检测
    const a = this.rx, b = this.ry;
    if (a === 0 || b === 0) return false;
    const dx = (pt.x - this.cx) / (a + this.style.strokeWidth / 2);
    const dy = (pt.y - this.cy) / (b + this.style.strokeWidth / 2);
    return dx * dx + dy * dy <= 1;
  }

  draw(ctx: CanvasRenderingContext2D) {
    ctx.save();
    ctx.globalAlpha = this.style.opacity;
    ctx.beginPath();
    ctx.ellipse(this.cx, this.cy, this.rx, this.ry, 0, 0, Math.PI * 2);
    if (this.style.fillColor && this.style.fillColor !== 'transparent') {
      ctx.fillStyle = this.style.fillColor;
      ctx.fill();
    }
    ctx.strokeStyle = this.style.strokeColor;
    ctx.lineWidth = this.style.strokeWidth;
    ctx.setLineDash(this.style.dash);
    ctx.stroke();
    ctx.restore();
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: { x: this.x, y: this.y, width: this.width, height: this.height },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): EllipseShape {
    const d = json.data as Record<string, unknown>;
    const s = new EllipseShape();
    s.x = d.x as number; s.y = d.y as number;
    s.width = d.width as number; s.height = d.height as number;
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) { this.x += dx; this.y += dy; }

  protected applyTransform(ox: number, oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const oX = (orig?.x as number) ?? this.x;
    const oY = (orig?.y as number) ?? this.y;
    const oW = (orig?.width as number) ?? this.width;
    const oH = (orig?.height as number) ?? this.height;
    const sw = this.style.strokeWidth;
    this.x = nx + sw + (oX - ox - sw) * sx;
    this.y = ny + sw + (oY - oy - sw) * sy;
    this.width = oW * sx;
    this.height = oH * sy;
  }

  clone(): EllipseShape {
    const s = new EllipseShape();
    Object.assign(s, this, { style: { ...this.style } });
    return s;
  }
}

// ============================================================
// 8. 文本
// ============================================================

export class TextShape extends Shape {
  x = 0; y = 0;
  text = '';
  fontSize = 20;
  fontFamily = 'Arial, sans-serif';
  textAlign: CanvasTextAlign = 'left';
  textBaseline: CanvasTextBaseline = 'top';

  get type() { return 'text'; }

  getBoundingBox(): BoundingBox {
    // 使用 canvas 测量文本尺寸
    const canvas = document.createElement('canvas');
    const ctx = canvas.getContext('2d')!;
    ctx.font = `${this.fontSize}px ${this.fontFamily}`;
    const metrics = ctx.measureText(this.text);
    return {
      x: this.x - 2, y: this.y - 2,
      width: metrics.width + 4,
      height: this.fontSize + 4,
    };
  }

  containsPoint(pt: Point, _zoom: number): boolean {
    const bb = this.getBoundingBox();
    return pt.x >= bb.x && pt.x <= bb.x + bb.width && pt.y >= bb.y && pt.y <= bb.y + bb.height;
  }

  draw(ctx: CanvasRenderingContext2D) {
    ctx.save();
    ctx.globalAlpha = this.style.opacity;
    ctx.font = `${this.fontSize}px ${this.fontFamily}`;
    ctx.textAlign = this.textAlign;
    ctx.textBaseline = this.textBaseline;
    if (this.style.fillColor && this.style.fillColor !== 'transparent') {
      ctx.fillStyle = this.style.fillColor;
      ctx.fillText(this.text, this.x, this.y);
    }
    ctx.strokeStyle = this.style.strokeColor;
    ctx.lineWidth = this.style.strokeWidth;
    ctx.strokeText(this.text, this.x, this.y);
    ctx.restore();
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: {
        x: this.x, y: this.y, text: this.text,
        fontSize: this.fontSize, fontFamily: this.fontFamily,
        textAlign: this.textAlign, textBaseline: this.textBaseline,
      },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): TextShape {
    const d = json.data as Record<string, unknown>;
    const s = new TextShape();
    s.x = d.x as number; s.y = d.y as number;
    s.text = d.text as string;
    s.fontSize = d.fontSize as number || 20;
    s.fontFamily = d.fontFamily as string || 'Arial, sans-serif';
    s.textAlign = (d.textAlign as CanvasTextAlign) || 'left';
    s.textBaseline = (d.textBaseline as CanvasTextBaseline) || 'top';
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) { this.x += dx; this.y += dy; }

  protected applyTransform(ox: number, oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const oX = (orig?.x as number) ?? this.x;
    const oY = (orig?.y as number) ?? this.y;
    const oFontSize = (orig?.fontSize as number) ?? this.fontSize;
    // 文本按垂直缩放比放大/缩小字号（BB padding = 2）
    this.x = nx + 2 + (oX - ox - 2) * sx;
    this.y = ny + 2 + (oY - oy - 2) * sy;
    this.fontSize = Math.max(4, Math.round(oFontSize * Math.abs(sy)));
  }

  clone(): TextShape {
    const s = new TextShape();
    Object.assign(s, this, { style: { ...this.style } });
    return s;
  }
}

// ============================================================
// 9. 图片层
// ============================================================

export class ImageShape extends Shape {
  x = 0; y = 0; width = 0; height = 0;
  src = '';
  /** 旋转角度（度），仅支持 0/90/180/270 —— 保证轴对齐 bbox 逻辑简单可用 */
  rotation = 0;
  /** 水平翻转（沿世界 X 轴镜像；先做翻转再做旋转，翻转在最终视觉的 X/Y 上生效） */
  flipX = false;
  /** 垂直翻转 */
  flipY = false;
  private imgElement: HTMLImageElement | null = null;
  // 图片加载完成后的回调，用于触发画布重绘
  onImageLoaded?: () => void;

  get type() { return 'image'; }

  /** 图片旋转/翻转始终围绕自身中心；x/y/width/height 存的是"源尺寸/源左上角" */
  private get centerX() { return this.x + this.width / 2; }
  private get centerY() { return this.y + this.height / 2; }

  getBoundingBox(): BoundingBox {
    // 90/270 旋转 → 视觉 bbox 宽高互换，中心保持
    const rotated = this.rotation === 90 || this.rotation === 270;
    const bbW = rotated ? this.height : this.width;
    const bbH = rotated ? this.width : this.height;
    return {
      x: this.centerX - bbW / 2,
      y: this.centerY - bbH / 2,
      width: bbW,
      height: bbH,
    };
  }

  containsPoint(pt: Point, _zoom: number): boolean {
    // 命中检测按可见的轴对齐 bbox 判断（含旋转后的视觉尺寸）
    const bb = this.getBoundingBox();
    return pt.x >= bb.x && pt.x <= bb.x + bb.width && pt.y >= bb.y && pt.y <= bb.y + bb.height;
  }

  draw(ctx: CanvasRenderingContext2D) {
    if (!this.imgElement) {
      this.imgElement = new Image();
      this.imgElement.crossOrigin = 'anonymous';
      this.imgElement.onload = () => { this.onImageLoaded?.(); };
      this.imgElement.src = this.src;
    }
    ctx.save();
    ctx.globalAlpha = this.style.opacity;
    // 变换顺序：平移到中心 → 翻转 → 旋转 → 以中心为原点绘制
    // 这样"翻转"永远在世界 X/Y 轴上镜像最终视觉（旋转后再翻转 = 镜像旋转后的图像）
    ctx.translate(this.centerX, this.centerY);
    if (this.flipX || this.flipY) {
      ctx.scale(this.flipX ? -1 : 1, this.flipY ? -1 : 1);
    }
    if (this.rotation) {
      ctx.rotate((this.rotation * Math.PI) / 180);
    }
    const halfW = this.width / 2;
    const halfH = this.height / 2;
    if (this.imgElement.complete && this.imgElement.naturalWidth > 0) {
      ctx.drawImage(this.imgElement, -halfW, -halfH, this.width, this.height);
    } else {
      // 占位符
      ctx.fillStyle = '#e0e0e0';
      ctx.fillRect(-halfW, -halfH, this.width, this.height);
      ctx.fillStyle = '#999';
      ctx.font = '14px Arial';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText('图片加载中…', 0, 0);
    }
    ctx.restore();
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: {
        x: this.x, y: this.y, width: this.width, height: this.height, src: this.src,
        rotation: this.rotation, flipX: this.flipX, flipY: this.flipY,
      },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): ImageShape {
    const d = json.data as Record<string, unknown>;
    const s = new ImageShape();
    s.x = d.x as number; s.y = d.y as number;
    s.width = d.width as number; s.height = d.height as number;
    s.src = d.src as string;
    s.rotation = (d.rotation as number) || 0;
    s.flipX = (d.flipX as boolean) || false;
    s.flipY = (d.flipY as boolean) || false;
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) { this.x += dx; this.y += dy; }

  protected applyTransform(_ox: number, _oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const oW = (orig?.width as number) ?? this.width;
    const oH = (orig?.height as number) ?? this.height;
    const rot = (orig?.rotation as number) ?? this.rotation;
    const rotated = rot === 90 || rot === 270;
    // originalBox（视觉 bbox）尺寸：90/270 时与源尺寸互换
    const oBBw = rotated ? oH : oW;
    const oBBh = rotated ? oW : oH;
    // 缩放后的视觉 bbox 尺寸
    const newBBw = oBBw * sx;
    const newBBh = oBBh * sy;
    // 反解出新的源尺寸（90/270 时视觉 bbox 的宽/高对应源的高/宽）
    this.width = rotated ? newBBh : newBBw;
    this.height = rotated ? newBBw : newBBh;
    // 由新视觉 bbox 左上角 (nx, ny) 反推中心，再算出新的 x/y
    const nCX = nx + newBBw / 2;
    const nCY = ny + newBBh / 2;
    this.x = nCX - this.width / 2;
    this.y = nCY - this.height / 2;
  }

  clone(): ImageShape {
    const s = new ImageShape();
    Object.assign(s, this, { style: { ...this.style }, imgElement: null });
    return s;
  }
}

// ============================================================
// 9b. 马赛克
// ============================================================

/**
 * 马赛克矩形。工作原理：
 *  1. 拖拽时只显示"半透明预览框"（不做实际像素化，避免抖动开销）
 *  2. 完成拖拽后（DrawingEngine.finishShape）把此矩形下方的所有内容渲染到离屏 canvas，
 *     再下采样到 (width/pixelSize) 大小，编码为 dataURL 存到 sampledSrc 中
 *  3. 绘制时用 imageSmoothingEnabled=false 上采样回原尺寸，形成方块化的马赛克视觉
 *
 * 优点：
 *  - 一次烘焙，永久保存像素快照，即使原图更换/删除也保持不变
 *  - 数据量小（30×30 的 PNG ~1KB），可 JSON 序列化
 *  - 支持完整的选中/移动/缩放/删除/撤销
 *
 * 局限：
 *  - 移动后不会自动重新采样底层（因为记录的是"当时"的像素）—— 这也是常见马赛克工具的行为
 */
export class MosaicShape extends Shape {
  x = 0; y = 0; width = 0; height = 0;
  /** 像素块大小（世界坐标下），越大越模糊；默认 10 */
  pixelSize = 10;
  /** 采样后的像素 dataURL（PNG，尺寸 ~ width/pixelSize × height/pixelSize） */
  sampledSrc = '';
  /** 是否已烘焙（未烘焙时用半透明预览框绘制） */
  baked = false;

  private imgElement: HTMLImageElement | null = null;
  onImageLoaded?: () => void;

  get type() { return 'mosaic'; }

  getBoundingBox(): BoundingBox {
    return { x: this.x, y: this.y, width: this.width, height: this.height };
  }

  containsPoint(pt: Point, _zoom: number): boolean {
    return pt.x >= this.x && pt.x <= this.x + this.width && pt.y >= this.y && pt.y <= this.y + this.height;
  }

  draw(ctx: CanvasRenderingContext2D) {
    if (this.width <= 0 || this.height <= 0) return;
    ctx.save();
    ctx.globalAlpha = this.style.opacity;

    if (this.baked && this.sampledSrc) {
      if (!this.imgElement) {
        this.imgElement = new Image();
        this.imgElement.onload = () => { this.onImageLoaded?.(); };
        this.imgElement.src = this.sampledSrc;
      }
      if (this.imgElement.complete && this.imgElement.naturalWidth > 0) {
        // 关闭平滑：低分辨率 PNG 上采样 → 方块效果
        const prevSmooth = ctx.imageSmoothingEnabled;
        ctx.imageSmoothingEnabled = false;
        ctx.drawImage(this.imgElement, this.x, this.y, this.width, this.height);
        ctx.imageSmoothingEnabled = prevSmooth;
      } else {
        // 采样图未加载完时先给个占位灰
        ctx.fillStyle = '#c8ccd6';
        ctx.fillRect(this.x, this.y, this.width, this.height);
      }
    } else {
      // 拖拽绘制时的预览：半透明色块 + 虚线框（提示"还没烘焙"）
      ctx.fillStyle = 'rgba(120, 130, 160, 0.35)';
      ctx.fillRect(this.x, this.y, this.width, this.height);
      ctx.strokeStyle = '#6d5df4';
      ctx.lineWidth = 1;
      ctx.setLineDash([4, 4]);
      ctx.strokeRect(this.x, this.y, this.width, this.height);
      ctx.setLineDash([]);
    }
    ctx.restore();
  }

  toJSON(): ShapeJSON {
    return {
      type: this.type,
      style: { ...this.style },
      data: {
        x: this.x, y: this.y, width: this.width, height: this.height,
        pixelSize: this.pixelSize,
        sampledSrc: this.sampledSrc,
        baked: this.baked,
      },
      zIndex: this.zIndex,
      visible: this.visible,
      locked: this.locked,
    };
  }

  static fromJSON(json: ShapeJSON): MosaicShape {
    const d = json.data as Record<string, unknown>;
    const s = new MosaicShape();
    s.x = d.x as number; s.y = d.y as number;
    s.width = d.width as number; s.height = d.height as number;
    s.pixelSize = (d.pixelSize as number) || 10;
    s.sampledSrc = (d.sampledSrc as string) || '';
    s.baked = (d.baked as boolean) || false;
    s.style = json.style as ShapeStyle;
    s.zIndex = json.zIndex;
    s.visible = json.visible;
    s.locked = json.locked;
    return s;
  }

  translate(dx: number, dy: number) { this.x += dx; this.y += dy; }

  protected applyTransform(ox: number, oy: number, nx: number, ny: number, sx: number, sy: number, orig?: Record<string, unknown>) {
    const oX = (orig?.x as number) ?? this.x;
    const oY = (orig?.y as number) ?? this.y;
    const oW = (orig?.width as number) ?? this.width;
    const oH = (orig?.height as number) ?? this.height;
    // MosaicShape 的 BB 就是自身 x/y/w/h（无 stroke padding）
    this.x = nx + (oX - ox) * sx;
    this.y = ny + (oY - oy) * sy;
    this.width = oW * sx;
    this.height = oH * sy;
  }

  clone(): MosaicShape {
    const s = new MosaicShape();
    Object.assign(s, this, { style: { ...this.style }, imgElement: null });
    return s;
  }
}

// ============================================================
// 10. 形状工厂（反序列化）
// ============================================================

const shapeRegistry: Record<string, { fromJSON: (json: ShapeJSON) => Shape }> = {
  freehand: FreehandShape,
  line: LineShape,
  rect: RectShape,
  ellipse: EllipseShape,
  text: TextShape,
  image: ImageShape,
  mosaic: MosaicShape,
};

export function shapeFromJSON(json: ShapeJSON): Shape | null {
  const cls = shapeRegistry[json.type];
  if (!cls) return null;
  return cls.fromJSON(json);
}

// ============================================================
// 11. 绘制引擎（核心）
// ============================================================

export class DrawingEngine {
  canvas: HTMLCanvasElement;
  ctx: CanvasRenderingContext2D;
  shapes: Shape[] = [];
  selectedShapes: Set<Shape> = new Set();

  // 工具状态
  currentTool: ToolName = TOOL_NAMES.PEN;
  currentStyle: ShapeStyle = {
    strokeColor: '#000000',
    fillColor: 'transparent',
    strokeWidth: 3,
    opacity: 1,
    dash: [],
  };
  currentFontSize = 20;
  /** 马赛克像素块大小（世界坐标）。数值越大，方块越粗糙 */
  currentPixelSize = 10;
  backgroundType: BackgroundType = 'blank';
  backgroundImage: HTMLImageElement | null = null;

  // 视图变换
  offsetX = 0;
  offsetY = 0;
  zoom = 1;

  // 绘制状态
  isDrawing = false;
  currentShape: Shape | null = null;
  startPoint: Point = { x: 0, y: 0 };
  lastPoint: Point = { x: 0, y: 0 };

  // 选择/变换状态
  isDragging = false;
  isResizing = false;
  resizeHandle: string | null = null;
  // 记录 resize 起始时的目标形状 BoundingBox 集合（用于精准计算）
  resizeStartBoxes: Map<Shape, BoundingBox> = new Map();
  // 记录 resize 起始时的形状几何快照（避免累积误差）
  resizeStartData: Map<Shape, Record<string, unknown>> = new Map();
  resizeStartPoint: Point = { x: 0, y: 0 };
  resizeKeepRatio = false;
  dragStartPoint: Point = { x: 0, y: 0 };
  dragStartPositions: Map<Shape, { x: number; y: number }> = new Map();

  // 平移状态
  isPanning = false;
  panStart: Point = { x: 0, y: 0 };
  panOffsetStart: Point = { x: 0, y: 0 };

  // 撤销/重做
  private undoStack: string[] = [];
  private redoStack: string[] = [];
  maxHistory = 50;
  private lastSaveState = 0;

  // 徽标文字
  watermarkText = '';

  // ==== 图片裁剪模式 ====
  /** 正在裁剪的目标图片；null 表示未进入裁剪模式 */
  cropTarget: ImageShape | null = null;
  /** 裁剪选框（世界坐标）—— 初始等于图片视觉 bbox，可拖拽/缩放 */
  cropRect: BoundingBox | null = null;
  /** 裁剪交互状态 */
  private cropDragMode: 'none' | 'move' | 'resize' = 'none';
  private cropResizeHandle: string | null = null;
  private cropDragStart: Point = { x: 0, y: 0 };
  private cropRectStart: BoundingBox | null = null;
  /** 裁剪确认回调（UI 用来知道模式结束，同步按钮显隐） */
  onCropExit?: () => void;

  // 绘图动画帧
  private rafId = 0;

  // 图片加载回调
  onImageInsert?: (file: File) => void;

  private _dpr = 1;

  constructor(canvas: HTMLCanvasElement) {
    this.canvas = canvas;
    this.ctx = canvas.getContext('2d')!;
    this._dpr = Math.min(window.devicePixelRatio || 1, 2);
    this.resizeCanvas();
    this.saveState();
  }

  /** 适配高 DPI 的尺寸（只调整像素缓冲区；显示尺寸由外部 CSS 决定） */
  resizeCanvas(width?: number, height?: number) {
    const rect = this.canvas.getBoundingClientRect();
    const w = width ?? rect.width;
    const h = height ?? rect.height;
    if (w <= 0 || h <= 0) return;
    this.canvas.width = Math.round(w * this._dpr);
    this.canvas.height = Math.round(h * this._dpr);
    this.ctx.setTransform(this._dpr, 0, 0, this._dpr, 0, 0);
    this.render();
  }

  /** 获取逻辑坐标（从屏幕坐标转换） */
  getLogicalPos(clientX: number, clientY: number): Point {
    const rect = this.canvas.getBoundingClientRect();
    return {
      x: (clientX - rect.left - this.offsetX) / this.zoom,
      y: (clientY - rect.top - this.offsetY) / this.zoom,
    };
  }

  // ============================================================
  // 11a. 绘制（背景 + 所有形状）
  // ============================================================

  render() {
    if (this.rafId) cancelAnimationFrame(this.rafId);
    this.rafId = requestAnimationFrame(() => this.drawAll());
  }

  private drawAll() {
    const ctx = this.ctx;
    const w = this.canvas.width / this._dpr;
    const h = this.canvas.height / this._dpr;

    ctx.save();
    ctx.setTransform(this._dpr, 0, 0, this._dpr, 0, 0);
    // 清空
    ctx.clearRect(0, 0, w, h);

    // 背景
    this.drawBackground(ctx, w, h);

    // 应用视图变换
    ctx.save();
    ctx.translate(this.offsetX, this.offsetY);
    ctx.scale(this.zoom, this.zoom);

    // 绘制所有形状
    const sorted = [...this.shapes].sort((a, b) => a.zIndex - b.zIndex);
    for (const shape of sorted) {
      if (!shape.visible) continue;
      // 让 ImageShape / MosaicShape 在图片加载完后触发重绘
      if ((shape instanceof ImageShape || shape instanceof MosaicShape) && !shape.onImageLoaded) {
        shape.onImageLoaded = () => this.render();
      }
      shape.draw(ctx);
    }

    // 绘制选中形状的句柄
    for (const shape of this.selectedShapes) {
      shape.drawSelectionHandles(ctx, this.zoom);
    }

    // 绘制当前正在绘制的形状
    if (this.currentShape) {
      this.currentShape.draw(ctx);
    }

    // 裁剪 overlay：暗色蒙版 + 选框 + 8 个句柄
    // 世界坐标空间下绘制，与图片对齐
    if (this.cropTarget && this.cropRect) {
      this.drawCropOverlay(ctx);
    }

    ctx.restore();

    // 水印
    if (this.watermarkText) {
      ctx.save();
      ctx.fillStyle = 'rgba(0,0,0,0.08)';
      ctx.font = '12px Arial';
      ctx.textAlign = 'right';
      ctx.textBaseline = 'bottom';
      ctx.fillText(this.watermarkText, w - 8, h - 8);
      ctx.restore();
    }

    ctx.restore();
  }

  private drawBackground(ctx: CanvasRenderingContext2D, w: number, h: number) {
    ctx.save();
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, w, h);

    const gridSize = 20;

    switch (this.backgroundType) {
      case 'grid':
        ctx.strokeStyle = '#e0e0e0';
        ctx.lineWidth = 0.5;
        for (let x = 0; x <= w; x += gridSize) {
          ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
        }
        for (let y = 0; y <= h; y += gridSize) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
        }
        break;
      case 'dot':
        ctx.fillStyle = '#d0d0d0';
        for (let x = gridSize; x < w; x += gridSize) {
          for (let y = gridSize; y < h; y += gridSize) {
            ctx.beginPath(); ctx.arc(x, y, 1, 0, Math.PI * 2); ctx.fill();
          }
        }
        break;
      case 'lined':
        ctx.strokeStyle = '#d0d0d0';
        ctx.lineWidth = 0.5;
        const lineGap = 28;
        for (let y = lineGap; y < h; y += lineGap) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
        }
        // 红线
        ctx.strokeStyle = '#ffd0d0';
        ctx.lineWidth = 1;
        for (let y = lineGap; y < h; y += lineGap * 2) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
        }
        break;
      case 'cross':
        ctx.strokeStyle = '#e0e0e0';
        ctx.lineWidth = 0.5;
        for (let x = 0; x <= w; x += gridSize) {
          ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
        }
        for (let y = 0; y <= h; y += gridSize) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
        }
        // 加粗中心十字
        ctx.strokeStyle = '#c0c0c0';
        ctx.lineWidth = 1;
        ctx.beginPath(); ctx.moveTo(w / 2, 0); ctx.lineTo(w / 2, h); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(0, h / 2); ctx.lineTo(w, h / 2); ctx.stroke();
        break;
      case 'graph':
        ctx.strokeStyle = '#e0e0e0';
        ctx.lineWidth = 0.5;
        for (let x = 0; x <= w; x += gridSize) {
          ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
        }
        for (let y = 0; y <= h; y += gridSize) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
        }
        // 每 5 格加粗
        ctx.strokeStyle = '#d0d0d0';
        ctx.lineWidth = 1;
        for (let x = 0; x <= w; x += gridSize * 5) {
          ctx.beginPath(); ctx.moveTo(x, 0); ctx.lineTo(x, h); ctx.stroke();
        }
        for (let y = 0; y <= h; y += gridSize * 5) {
          ctx.beginPath(); ctx.moveTo(0, y); ctx.lineTo(w, y); ctx.stroke();
        }
        break;
      case 'music':
        // 五线谱
        ctx.strokeStyle = '#d0d0d0';
        ctx.lineWidth = 0.8;
        for (let y = 100; y < h - 50; y += 40) {
          for (let i = 0; i < 5; i++) {
            ctx.beginPath(); ctx.moveTo(0, y + i * 4); ctx.lineTo(w, y + i * 4); ctx.stroke();
          }
        }
        break;
      default:
        break;
    }
    ctx.restore();
  }

  /**
   * 绘制裁剪 overlay（在已应用视图变换的 ctx 上，即世界坐标空间）。
   *   1. 用一个巨大的填充矩形 + evenodd 挖出选框洞 → 选框外变暗
   *   2. 高亮选框（虚线）
   *   3. 8 个 resize 句柄
   * 让用户看清"哪部分会被保留"。
   */
  private drawCropOverlay(ctx: CanvasRenderingContext2D) {
    if (!this.cropRect) return;
    const r = this.cropRect;

    ctx.save();
    // 1) 用 even-odd 规则挖洞：外层大矩形 + 选框反向路径
    //    大矩形取 canvas 尺寸的 20 倍，覆盖任何缩放/平移后的可视范围
    const canvasW = this.canvas.width / this._dpr;
    const canvasH = this.canvas.height / this._dpr;
    const bigSize = Math.max(canvasW, canvasH) * 20 / this.zoom;
    const bigX = -bigSize;
    const bigY = -bigSize;
    const bigW = bigSize * 2;
    const bigH = bigSize * 2;

    ctx.beginPath();
    ctx.rect(bigX, bigY, bigW, bigH);
    // 反向绘制内框（evenodd 挖空）
    ctx.rect(r.x + r.width, r.y, -r.width, r.height);
    ctx.fillStyle = 'rgba(20, 24, 34, 0.55)';
    ctx.fill('evenodd');

    // 2) 选框边界
    ctx.strokeStyle = '#ffffff';
    ctx.lineWidth = 1.5 / this.zoom;
    ctx.setLineDash([]);
    ctx.strokeRect(r.x, r.y, r.width, r.height);
    ctx.strokeStyle = '#6d5df4';
    ctx.lineWidth = 1 / this.zoom;
    ctx.setLineDash([6 / this.zoom, 4 / this.zoom]);
    ctx.strokeRect(r.x, r.y, r.width, r.height);
    ctx.setLineDash([]);

    // 3) 三分线（辅助构图）
    ctx.strokeStyle = 'rgba(255,255,255,0.4)';
    ctx.lineWidth = 0.8 / this.zoom;
    for (let i = 1; i < 3; i++) {
      const xx = r.x + (r.width * i) / 3;
      const yy = r.y + (r.height * i) / 3;
      ctx.beginPath(); ctx.moveTo(xx, r.y); ctx.lineTo(xx, r.y + r.height); ctx.stroke();
      ctx.beginPath(); ctx.moveTo(r.x, yy); ctx.lineTo(r.x + r.width, yy); ctx.stroke();
    }

    // 4) 8 个句柄
    const hs = 10 / this.zoom;
    const half = hs / 2;
    const handles = this.cropHandles(r);
    ctx.fillStyle = '#ffffff';
    ctx.strokeStyle = '#6d5df4';
    ctx.lineWidth = 1.5 / this.zoom;
    for (const p of Object.values(handles)) {
      ctx.fillRect(p.x - half, p.y - half, hs, hs);
      ctx.strokeRect(p.x - half, p.y - half, hs, hs);
    }

    ctx.restore();
  }

  /** 计算裁剪框 8 个句柄的世界坐标 */
  private cropHandles(r: BoundingBox): Record<string, Point> {
    return {
      nw: { x: r.x,               y: r.y },
      n:  { x: r.x + r.width / 2, y: r.y },
      ne: { x: r.x + r.width,     y: r.y },
      e:  { x: r.x + r.width,     y: r.y + r.height / 2 },
      se: { x: r.x + r.width,     y: r.y + r.height },
      s:  { x: r.x + r.width / 2, y: r.y + r.height },
      sw: { x: r.x,               y: r.y + r.height },
      w:  { x: r.x,               y: r.y + r.height / 2 },
    };
  }

  /** 判断点是否命中裁剪框的某个句柄（公开：UI 层用于设置光标） */
  cropHitTestHandlePublic(pt: Point): string | null {
    return this.cropHitTestHandle(pt);
  }

  /** 判断点是否命中裁剪框的某个句柄 */
  private cropHitTestHandle(pt: Point): string | null {
    if (!this.cropRect) return null;
    const hs = 12 / this.zoom;
    const half = hs / 2;
    for (const [key, pos] of Object.entries(this.cropHandles(this.cropRect))) {
      if (Math.abs(pt.x - pos.x) <= half && Math.abs(pt.y - pos.y) <= half) return key;
    }
    return null;
  }

  // ============================================================
  // 11b. 鼠标/触控事件处理
  // ============================================================
  // ============================================================

  onPointerDown(clientX: number, clientY: number, shiftKey = false) {
    const pos = this.getLogicalPos(clientX, clientY);

    // 裁剪模式：所有交互被裁剪框接管，其它工具停用
    if (this.cropTarget && this.cropRect) {
      const handle = this.cropHitTestHandle(pos);
      if (handle) {
        this.cropDragMode = 'resize';
        this.cropResizeHandle = handle;
        this.cropDragStart = pos;
        this.cropRectStart = { ...this.cropRect };
        return;
      }
      // 点在选框内 → 移动模式
      const r = this.cropRect;
      if (pos.x >= r.x && pos.x <= r.x + r.width && pos.y >= r.y && pos.y <= r.y + r.height) {
        this.cropDragMode = 'move';
        this.cropDragStart = pos;
        this.cropRectStart = { ...r };
        return;
      }
      // 选框外点击 → 忽略（不 deselect，也不做任何绘制）
      return;
    }

    // 选择工具
    if (this.currentTool === TOOL_NAMES.SELECT) {
      // 先检查是否在选中对象的句柄上
      for (const shape of this.selectedShapes) {
        const handle = shape.hitTestHandle(pos, this.zoom);
        if (handle) {
          this.isResizing = true;
          this.resizeHandle = handle;
          this.startPoint = pos;
          this.resizeStartPoint = pos;
          this.resizeKeepRatio = shiftKey;
          // 记录所有选中形状 resize 前的 BB（含 stroke padding）和几何快照
          this.resizeStartBoxes.clear();
          this.resizeStartData.clear();
          this.selectedShapes.forEach(s => {
            this.resizeStartBoxes.set(s, { ...s.getBoundingBox() });
            // 深拷贝 toJSON().data 作为几何原始快照
            this.resizeStartData.set(s, JSON.parse(JSON.stringify(s.toJSON().data)));
          });
          return;
        }
      }

      // 检查是否在选中对象上
      for (const shape of this.selectedShapes) {
        if (shape.containsPoint(pos, this.zoom)) {
          this.isDragging = true;
          this.dragStartPoint = pos;
          this.dragStartPositions.clear();
          this.selectedShapes.forEach(s => {
            const bb = s.getBoundingBox();
            this.dragStartPositions.set(s, { x: bb.x, y: bb.y });
          });
          return;
        }
      }

      // 点击空白区域
      if (!shiftKey) this.deselectAll();
      // 从后往前检测
      for (let i = this.shapes.length - 1; i >= 0; i--) {
        if (this.shapes[i].visible && this.shapes[i].containsPoint(pos, this.zoom)) {
          this.selectShape(this.shapes[i], shiftKey);
          this.isDragging = true;
          this.dragStartPoint = pos;
          this.dragStartPositions.clear();
          this.selectedShapes.forEach(s => {
            const bb = s.getBoundingBox();
            this.dragStartPositions.set(s, { x: bb.x, y: bb.y });
          });
          return;
        }
      }
      return;
    }

    // 平移工具
    if (this.currentTool === TOOL_NAMES.PAN) {
      this.isPanning = true;
      this.panStart = { x: clientX, y: clientY };
      this.panOffsetStart = { x: this.offsetX, y: this.offsetY };
      return;
    }

    // 绘制工具
    this.isDrawing = true;
    this.startPoint = pos;
    this.lastPoint = pos;

    switch (this.currentTool) {
      case TOOL_NAMES.PEN:
      case TOOL_NAMES.MARKER:
      case TOOL_NAMES.BRUSH: {
        const shape = new FreehandShape([pos]);
        shape.style = { ...this.currentStyle };
        if (this.currentTool === TOOL_NAMES.MARKER) {
          shape.style.opacity = 0.4;
          shape.style.strokeWidth = Math.max(shape.style.strokeWidth, 12);
        }
        if (this.currentTool === TOOL_NAMES.BRUSH) {
          shape.style.strokeWidth = Math.max(shape.style.strokeWidth, 8);
        }
        this.currentShape = shape;
        break;
      }
      case TOOL_NAMES.ERASER: {
        // 检测并删除形状
        for (let i = this.shapes.length - 1; i >= 0; i--) {
          if (this.shapes[i].visible && this.shapes[i].containsPoint(pos, this.zoom)) {
            this.shapes.splice(i, 1);
            this.saveState();
            this.render();
            return;
          }
        }
        // 如果没点到形状，用橡皮擦路径
        const eraser = new FreehandShape([pos]);
        eraser.style = { ...this.currentStyle, strokeColor: '#ffffff', strokeWidth: 20, fillColor: 'transparent' };
        this.currentShape = eraser;
        break;
      }
      case TOOL_NAMES.LINE:
      case TOOL_NAMES.ARROW: {
        const line = new LineShape();
        line.x1 = pos.x; line.y1 = pos.y;
        line.x2 = pos.x; line.y2 = pos.y;
        line.isArrow = this.currentTool === TOOL_NAMES.ARROW;
        line.style = { ...this.currentStyle };
        this.currentShape = line;
        break;
      }
      case TOOL_NAMES.RECT:
      case TOOL_NAMES.ROUND_RECT: {
        const rect = new RectShape();
        rect.x = pos.x; rect.y = pos.y;
        rect.width = 0; rect.height = 0;
        rect.radius = this.currentTool === TOOL_NAMES.ROUND_RECT ? 10 : 0;
        rect.style = { ...this.currentStyle };
        this.currentShape = rect;
        break;
      }
      case TOOL_NAMES.ELLIPSE: {
        const ellipse = new EllipseShape();
        ellipse.x = pos.x; ellipse.y = pos.y;
        ellipse.width = 0; ellipse.height = 0;
        ellipse.style = { ...this.currentStyle };
        this.currentShape = ellipse;
        break;
      }
      case TOOL_NAMES.MOSAIC: {
        // 马赛克：拖出矩形 → 松开时烘焙。此处只创建预览壳
        const mosaic = new MosaicShape();
        mosaic.x = pos.x; mosaic.y = pos.y;
        mosaic.width = 0; mosaic.height = 0;
        mosaic.pixelSize = Math.max(2, this.currentPixelSize);
        // 沿用一份 style，主要是 opacity（下方不会用到 stroke/fill 但保持一致）
        mosaic.style = { ...this.currentStyle };
        this.currentShape = mosaic;
        break;
      }
      case TOOL_NAMES.TEXT: {
        // 首次点击创建空文本，双击编辑
        const text = new TextShape();
        text.x = pos.x; text.y = pos.y;
        text.text = '双击编辑';
        text.fontSize = this.currentFontSize;
        text.style = { ...this.currentStyle, fillColor: this.currentStyle.strokeColor, strokeWidth: 0 };
        this.currentShape = text;
        // 立即提交
        this.finishShape();
        break;
      }
    }
    this.render();
  }

  onPointerMove(clientX: number, clientY: number, shiftKey = false) {
    // 裁剪模式：调整选框
    if (this.cropTarget && this.cropRect && this.cropDragMode !== 'none' && this.cropRectStart) {
      const pos = this.getLogicalPos(clientX, clientY);
      const dx = pos.x - this.cropDragStart.x;
      const dy = pos.y - this.cropDragStart.y;
      const bounds = this.cropTargetBounds();
      if (this.cropDragMode === 'move') {
        // 移动整个选框，但夹在图片视觉 bbox 内
        let nx = this.cropRectStart.x + dx;
        let ny = this.cropRectStart.y + dy;
        nx = Math.max(bounds.x, Math.min(nx, bounds.x + bounds.width - this.cropRectStart.width));
        ny = Math.max(bounds.y, Math.min(ny, bounds.y + bounds.height - this.cropRectStart.height));
        this.cropRect = { x: nx, y: ny, width: this.cropRectStart.width, height: this.cropRectStart.height };
      } else if (this.cropDragMode === 'resize' && this.cropResizeHandle) {
        // 复用通用 resize 算法，然后夹到图片边界内
        const newBB = computeResizedBox(this.cropRectStart, this.cropDragStart, pos, this.cropResizeHandle, shiftKey);
        this.cropRect = this.clampBoxTo(newBB, bounds);
      }
      this.render();
      return;
    }
    // 平移
    if (this.isPanning) {
      this.offsetX = this.panOffsetStart.x + (clientX - this.panStart.x);
      this.offsetY = this.panOffsetStart.y + (clientY - this.panStart.y);
      this.render();
      return;
    }

    // 拖动选择
    if (this.isDragging && this.currentTool === TOOL_NAMES.SELECT) {
      const pos = this.getLogicalPos(clientX, clientY);
      const dx = pos.x - this.dragStartPoint.x;
      const dy = pos.y - this.dragStartPoint.y;
      // 每次都以拖拽起点为基准计算偏移：先回到原始位置，再应用新偏移
      this.selectedShapes.forEach(s => {
        const startPos = this.dragStartPositions.get(s);
        if (startPos) {
          const curBB = s.getBoundingBox();
          // 抵消 stroke padding：dragStartPositions 存的是含 padding 的 BB
          s.translate(startPos.x - curBB.x, startPos.y - curBB.y);
          s.translate(dx, dy);
        }
      });
      this.render();
      return;
    }

    // Resize  — 通用句柄拖拽（支持所有形状类型 + Shift 等比）
    if (this.isResizing && this.resizeHandle) {
      const pos = this.getLogicalPos(clientX, clientY);
      const keepRatio = this.resizeKeepRatio || shiftKey;
      this.selectedShapes.forEach(shape => {
        const origBB = this.resizeStartBoxes.get(shape);
        const origData = this.resizeStartData.get(shape);
        if (!origBB) return;
        const newBB = computeResizedBox(origBB, this.resizeStartPoint, pos, this.resizeHandle, keepRatio);
        shape.resizeToBox(newBB, origBB, origData);
      });
      this.render();
      return;
    }

    // 绘制
    if (!this.isDrawing || !this.currentShape) return;
    const pos = this.getLogicalPos(clientX, clientY);

    switch (this.currentTool) {
      case TOOL_NAMES.PEN:
      case TOOL_NAMES.MARKER:
      case TOOL_NAMES.BRUSH:
      case TOOL_NAMES.ERASER: {
        (this.currentShape as FreehandShape).addPoint(pos);
        break;
      }
      case TOOL_NAMES.LINE:
      case TOOL_NAMES.ARROW: {
        const line = this.currentShape as LineShape;
        line.x2 = pos.x; line.y2 = pos.y;
        break;
      }
      case TOOL_NAMES.RECT:
      case TOOL_NAMES.ROUND_RECT: {
        const rect = this.currentShape as RectShape;
        rect.x = Math.min(this.startPoint.x, pos.x);
        rect.y = Math.min(this.startPoint.y, pos.y);
        rect.width = Math.abs(pos.x - this.startPoint.x);
        rect.height = Math.abs(pos.y - this.startPoint.y);
        break;
      }
      case TOOL_NAMES.ELLIPSE: {
        const ellipse = this.currentShape as EllipseShape;
        ellipse.x = Math.min(this.startPoint.x, pos.x);
        ellipse.y = Math.min(this.startPoint.y, pos.y);
        ellipse.width = Math.abs(pos.x - this.startPoint.x);
        ellipse.height = Math.abs(pos.y - this.startPoint.y);
        break;
      }
      case TOOL_NAMES.MOSAIC: {
        const mosaic = this.currentShape as MosaicShape;
        mosaic.x = Math.min(this.startPoint.x, pos.x);
        mosaic.y = Math.min(this.startPoint.y, pos.y);
        mosaic.width = Math.abs(pos.x - this.startPoint.x);
        mosaic.height = Math.abs(pos.y - this.startPoint.y);
        break;
      }
    }
    this.render();
  }

  onPointerUp() {
    // 裁剪模式：结束拖拽
    if (this.cropTarget && this.cropDragMode !== 'none') {
      this.cropDragMode = 'none';
      this.cropResizeHandle = null;
      this.cropRectStart = null;
      return;
    }
    if (this.isPanning) { this.isPanning = false; return; }
    if (this.isDragging) {
      this.isDragging = false;
      this.saveState();
      return;
    }
    if (this.isResizing) {
      this.isResizing = false;
      this.resizeHandle = null;
      this.resizeStartBoxes.clear();
      this.resizeStartData.clear();
      this.saveState();
      return;
    }
    if (!this.isDrawing) return;
    this.isDrawing = false;
    this.finishShape();
  }

  private finishShape() {
    if (!this.currentShape) return;
    // 对于矩形/椭圆/马赛克，丢弃太小的情况
    if (this.currentShape instanceof RectShape || this.currentShape instanceof EllipseShape || this.currentShape instanceof MosaicShape) {
      const bb = this.currentShape.getBoundingBox();
      if (bb.width < 3 && bb.height < 3) {
        this.currentShape = null;
        this.render();
        return;
      }
    }
    // 对于线条，丢弃太短的情况
    if (this.currentShape instanceof LineShape) {
      const dx = this.currentShape.x2 - this.currentShape.x1;
      const dy = this.currentShape.y2 - this.currentShape.y1;
      if (Math.hypot(dx, dy) < 3) {
        this.currentShape = null;
        this.render();
        return;
      }
    }
    // 自由画笔至少需要 2 个点
    if (this.currentShape instanceof FreehandShape && this.currentShape.points.length < 2) {
      this.currentShape = null;
      this.render();
      return;
    }

    this.currentShape.zIndex = this.shapes.length;
    // 马赛克：入栈前先烘焙（把该矩形下方现有内容采样成低分辨率 PNG）
    if (this.currentShape instanceof MosaicShape) {
      this.bakeMosaic(this.currentShape);
    }
    this.shapes.push(this.currentShape);
    this.currentShape = null;
    this.saveState();
    this.render();
  }

  /**
   * 对指定 MosaicShape 进行"烘焙"：
   *   1. 把它下方（zIndex < it.zIndex）所有可见 shape 渲染到离屏 canvas；
   *   2. 从中裁出马赛克区域，缩放到 (w/pixelSize × h/pixelSize) —— 这一步做了颜色平均；
   *   3. 编码为 PNG dataURL 存到 shape.sampledSrc。
   * 绘制时用 imageSmoothingEnabled=false 上采样即可得到方块效果。
   */
  private bakeMosaic(mosaic: MosaicShape) {
    if (mosaic.width <= 0 || mosaic.height <= 0) return;
    const px = Math.max(2, mosaic.pixelSize);
    // 采样图尺寸：至少 1×1，向上取整避免为 0
    const sampledW = Math.max(1, Math.round(mosaic.width / px));
    const sampledH = Math.max(1, Math.round(mosaic.height / px));

    // 1) 把马赛克下方内容画到一张"世界坐标"离屏 canvas 里
    //    离屏尺寸 = 马赛克宽高 × 一个中间倍数（3 倍），保证采样时有足够源信息、避免锯齿
    const sourceScale = 3;
    const srcW = Math.max(1, Math.round(mosaic.width * sourceScale));
    const srcH = Math.max(1, Math.round(mosaic.height * sourceScale));
    const srcCanvas = document.createElement('canvas');
    srcCanvas.width = srcW;
    srcCanvas.height = srcH;
    const sctx = srcCanvas.getContext('2d');
    if (!sctx) return;

    // 铺个白底，避免透明像素造成的采样歧义
    sctx.fillStyle = '#ffffff';
    sctx.fillRect(0, 0, srcW, srcH);

    // 把世界坐标 (mosaic.x, mosaic.y, mosaic.width, mosaic.height) 映射到整张离屏 canvas
    sctx.setTransform(sourceScale, 0, 0, sourceScale, -mosaic.x * sourceScale, -mosaic.y * sourceScale);

    // 收集需要绘制的 shape：所有可见、且 zIndex 严格小于 mosaic.zIndex 的
    // （此时 mosaic 尚未入栈，所以对现有 shapes 判断即可）
    const belowShapes = this.shapes.filter(s => s.visible && s !== mosaic);
    // 按 zIndex 升序绘制
    belowShapes.sort((a, b) => a.zIndex - b.zIndex);
    for (const s of belowShapes) {
      s.draw(sctx);
    }

    // 2) 缩到采样尺寸（浏览器 drawImage + 缩小 = 面积加权平均，等价于颜色平均）
    const smallCanvas = document.createElement('canvas');
    smallCanvas.width = sampledW;
    smallCanvas.height = sampledH;
    const smctx = smallCanvas.getContext('2d');
    if (!smctx) return;
    smctx.imageSmoothingEnabled = true;
    smctx.imageSmoothingQuality = 'medium';
    smctx.drawImage(srcCanvas, 0, 0, srcW, srcH, 0, 0, sampledW, sampledH);

    // 3) 编码为 PNG dataURL
    mosaic.sampledSrc = smallCanvas.toDataURL('image/png');
    mosaic.baked = true;
  }

  // ============================================================
  // 11c. 选择操作
  // ============================================================

  selectShape(shape: Shape, addToSelection = false) {
    if (!addToSelection) this.deselectAll();
    shape.selected = true;
    this.selectedShapes.add(shape);
    this.render();
  }

  deselectAll() {
    this.selectedShapes.forEach(s => s.selected = false);
    this.selectedShapes.clear();
    this.render();
  }

  deleteSelected() {
    if (this.selectedShapes.size === 0) return;
    this.shapes = this.shapes.filter(s => !this.selectedShapes.has(s));
    this.selectedShapes.clear();
    this.saveState();
    this.render();
  }

  selectAll() {
    this.shapes.forEach(s => { s.selected = true; this.selectedShapes.add(s); });
    this.render();
  }

  /**
   * 上移一层：把选中形状与"紧邻其上方那个未被选中的形状"交换 zIndex。
   * 逐个处理，避免多选时相互踩踏。
   *
   * 注意：不能简单 zIndex+=1 —— 那会导致两个 shape 的 zIndex 相等，
   *      normalizeZIndex 里的 sort 对相等元素保持插入顺序 → 结果没变（就是原 bug）。
   */
  bringForward() {
    if (this.selectedShapes.size === 0) return;
    // 按当前 zIndex 从高到低处理（更靠顶层的先移），避免选中集合内部互相拉扯
    const targets = [...this.selectedShapes].sort((a, b) => b.zIndex - a.zIndex);
    let changed = false;
    for (const s of targets) {
      // 找严格 zIndex 更高、且未被选中的最靠近它的形状
      let upper: Shape | null = null;
      for (const other of this.shapes) {
        if (other === s || this.selectedShapes.has(other)) continue;
        if (other.zIndex <= s.zIndex) continue;
        if (!upper || other.zIndex < upper.zIndex) upper = other;
      }
      if (upper) {
        const tmp = s.zIndex;
        s.zIndex = upper.zIndex;
        upper.zIndex = tmp;
        changed = true;
      }
    }
    if (changed) {
      this.normalizeZIndex();
      this.saveState();
      this.render();
    }
  }

  /** 下移一层：与"紧邻其下方那个未被选中的形状"交换 zIndex */
  sendBackward() {
    if (this.selectedShapes.size === 0) return;
    // 从低到高处理（更靠底层的先移）
    const targets = [...this.selectedShapes].sort((a, b) => a.zIndex - b.zIndex);
    let changed = false;
    for (const s of targets) {
      let lower: Shape | null = null;
      for (const other of this.shapes) {
        if (other === s || this.selectedShapes.has(other)) continue;
        if (other.zIndex >= s.zIndex) continue;
        if (!lower || other.zIndex > lower.zIndex) lower = other;
      }
      if (lower) {
        const tmp = s.zIndex;
        s.zIndex = lower.zIndex;
        lower.zIndex = tmp;
        changed = true;
      }
    }
    if (changed) {
      this.normalizeZIndex();
      this.saveState();
      this.render();
    }
  }

  private normalizeZIndex() {
    const sorted = [...this.shapes].sort((a, b) => a.zIndex - b.zIndex);
    sorted.forEach((s, i) => s.zIndex = i);
  }

  // ============================================================
  // 11d. 撤销/重做
  // ============================================================

  saveState() {
    const json = JSON.stringify(this.shapes.map(s => s.toJSON()));
    this.undoStack.push(json);
    if (this.undoStack.length > this.maxHistory) this.undoStack.shift();
    this.redoStack = [];
    this.lastSaveState = this.undoStack.length;
  }

  undo() {
    if (this.undoStack.length <= 1) return;
    this.redoStack.push(this.undoStack.pop()!);
    this.restoreFromStack();
  }

  redo() {
    if (this.redoStack.length === 0) return;
    this.undoStack.push(this.redoStack.pop()!);
    this.restoreFromStack();
  }

  private restoreFromStack() {
    const json = this.undoStack[this.undoStack.length - 1];
    this.shapes = (JSON.parse(json) as ShapeJSON[]).map(shapeFromJSON).filter(Boolean) as Shape[];
    this.selectedShapes.clear();
    this.render();
  }

  // ============================================================
  // 11e. 缩放/平移
  // ============================================================

  zoomIn() {
    this.zoom = Math.min(this.zoom * 1.25, 10);
    this.render();
  }

  zoomOut() {
    this.zoom = Math.max(this.zoom / 1.25, 0.1);
    this.render();
  }

  zoomReset() {
    this.zoom = 1;
    this.offsetX = 0;
    this.offsetY = 0;
    this.render();
  }

  zoomToFit() {
    if (this.shapes.length === 0) { this.zoomReset(); return; }
    const w = this.canvas.width / this._dpr;
    const h = this.canvas.height / this._dpr;
    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    for (const s of this.shapes) {
      const bb = s.getBoundingBox();
      if (bb.x < minX) minX = bb.x; if (bb.y < minY) minY = bb.y;
      if (bb.x + bb.width > maxX) maxX = bb.x + bb.width;
      if (bb.y + bb.height > maxY) maxY = bb.y + bb.height;
    }
    const padding = 40;
    const contentW = maxX - minX + padding * 2;
    const contentH = maxY - minY + padding * 2;
    if (contentW <= 0 || contentH <= 0) { this.zoomReset(); return; }
    const scaleX = w / contentW;
    const scaleY = h / contentH;
    this.zoom = Math.min(scaleX, scaleY, 5);
    this.offsetX = (w - (maxX + minX) * this.zoom) / 2;
    this.offsetY = (h - (maxY + minY) * this.zoom) / 2;
    this.render();
  }

  // ============================================================
  // 11f. 导入图片
  // ============================================================

  /**
   * 翻转图片。默认作用于当前选中的所有 ImageShape；
   * 若无选中，则作用于 fallbackShape（一般是"图片标注模式"下的背景图）。
   * 传入 fallbackShape=null 时严格只处理选中集合。
   */
  flipImages(axis: 'x' | 'y', fallbackShape?: ImageShape | null): boolean {
    const targets = this.collectImageTargets(fallbackShape);
    if (targets.length === 0) return false;
    for (const img of targets) {
      if (axis === 'x') img.flipX = !img.flipX;
      else img.flipY = !img.flipY;
    }
    this.saveState();
    this.render();
    return true;
  }

  /**
   * 旋转图片。dir=+90 顺时针，-90 逆时针，180 半圈。
   * 只支持 90 度的倍数（保证 bbox 逻辑简单）。
   */
  rotateImages(deltaDeg: number, fallbackShape?: ImageShape | null): boolean {
    const targets = this.collectImageTargets(fallbackShape);
    if (targets.length === 0) return false;
    for (const img of targets) {
      img.rotation = (((img.rotation + deltaDeg) % 360) + 360) % 360;
    }
    this.saveState();
    this.render();
    return true;
  }

  /** 收集"图片操作"的作用对象：优先选中，回退到 fallback（如背景图） */
  private collectImageTargets(fallbackShape?: ImageShape | null): ImageShape[] {
    const selected: ImageShape[] = [];
    this.selectedShapes.forEach(s => { if (s instanceof ImageShape) selected.push(s); });
    if (selected.length > 0) return selected;
    if (fallbackShape) return [fallbackShape];
    return [];
  }

  // ============================================================
  // 图片裁剪：进入模式 / 更新选框 / 确认 / 取消
  // ============================================================

  /**
   * 进入裁剪模式。target 为要裁剪的图片；若未传，则优先"选中的第一张图片"，回退到 fallback。
   * 返回是否成功进入。
   */
  enterCropMode(target?: ImageShape | null): boolean {
    let img: ImageShape | null = target || null;
    if (!img) {
      this.selectedShapes.forEach(s => { if (!img && s instanceof ImageShape) img = s; });
    }
    if (!img) return false;
    // 若图片是"锁定的背景图"（如图片标注模式）也允许裁剪 —— 用户显式点击是有意为之
    this.cropTarget = img;
    this.cropRect = this.getImageVisualBBox(img);
    this.cropDragMode = 'none';
    this.cropResizeHandle = null;
    // 裁剪期间清空选中，避免选中框与裁剪 UI 打架
    this.deselectAll();
    this.render();
    return true;
  }

  /**
   * 确认裁剪：把 cropRect 区域烘焙成新 PNG，替换目标图片的 src / 几何。
   *   - 会考虑图片的 rotation + flipX + flipY，绘制到离屏 canvas 后再裁
   *   - 裁剪成功后 rotation/flip 归零（因为像素已经烘进新图），后续变换有干净起点
   *   - 走 saveState() —— 支持撤销
   */
  async commitCrop(): Promise<boolean> {
    if (!this.cropTarget || !this.cropRect) return false;
    const img = this.cropTarget;
    const rect = this.cropRect;

    // 输出尺寸：按图片"1:1 源像素密度"估算，避免裁完就变模糊
    // 采样倍数取图片"源像素 / 视觉像素"的比值，再夹到 [1, 4]
    const visualBB = this.getImageVisualBBox(img);
    if (visualBB.width <= 0 || visualBB.height <= 0) return false;
    // rotation=90/270 时图片"源宽高"与视觉宽高互换
    const rotated = img.rotation === 90 || img.rotation === 270;
    const srcW = rotated ? img.height : img.width;
    const outputScale = Math.min(4, Math.max(1, srcW / visualBB.width * 1.0));
    const outW = Math.max(1, Math.round(rect.width * outputScale));
    const outH = Math.max(1, Math.round(rect.height * outputScale));

    // 用离屏 canvas 只绘制这一张图片（应用 rotation + flip），再切出 rect 区域
    const off = document.createElement('canvas');
    off.width = outW;
    off.height = outH;
    const octx = off.getContext('2d');
    if (!octx) return false;
    // 世界坐标 → 离屏 canvas：把 rect.x/y 平移到原点，再缩放到 outputScale
    octx.setTransform(outputScale, 0, 0, outputScale, -rect.x * outputScale, -rect.y * outputScale);

    // 等图片元素加载完（若 img.imgElement 还没就绪，先临时 new Image() 同步等待）
    const loaded = await this.ensureImageLoaded(img.src);
    if (!loaded) return false;

    // 用一份"临时 ImageShape"来复用现有绘制逻辑，避免复制变换代码
    const proxy = new ImageShape();
    proxy.x = img.x; proxy.y = img.y;
    proxy.width = img.width; proxy.height = img.height;
    proxy.src = img.src;
    proxy.rotation = img.rotation;
    proxy.flipX = img.flipX;
    proxy.flipY = img.flipY;
    proxy.style = { ...img.style };
    // 直接给它挂已加载完成的 HTMLImageElement，避免异步等待
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    (proxy as any).imgElement = loaded;
    proxy.draw(octx);

    // 生成新图 dataURL
    const newSrc = off.toDataURL('image/png');

    // 更新原图片：新 src、新几何（视觉 bbox = rect）、复位 rotation/flip
    img.src = newSrc;
    img.rotation = 0;
    img.flipX = false;
    img.flipY = false;
    img.x = rect.x;
    img.y = rect.y;
    img.width = rect.width;
    img.height = rect.height;
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    (img as any).imgElement = null; // 强制重新加载新的 dataURL

    this.exitCropMode();
    this.saveState();
    this.render();
    return true;
  }

  /** 取消裁剪 —— 恢复原样 */
  cancelCrop() {
    this.exitCropMode();
    this.render();
  }

  /** 私有：清理裁剪状态并通知 UI */
  private exitCropMode() {
    this.cropTarget = null;
    this.cropRect = null;
    this.cropDragMode = 'none';
    this.cropResizeHandle = null;
    this.cropRectStart = null;
    this.onCropExit?.();
  }

  /** 图片的视觉 bbox（考虑 rotation 后的轴对齐矩形） */
  private getImageVisualBBox(img: ImageShape): BoundingBox {
    return img.getBoundingBox();
  }

  /** 目标图片可裁范围（== 图片视觉 bbox） */
  private cropTargetBounds(): BoundingBox {
    if (!this.cropTarget) return { x: 0, y: 0, width: 0, height: 0 };
    return this.getImageVisualBBox(this.cropTarget);
  }

  /** 把 box 夹到 bounds 内（保持 box 尺寸不小于 4） */
  private clampBoxTo(box: BoundingBox, bounds: BoundingBox): BoundingBox {
    const MIN = 4;
    let x = box.x, y = box.y, w = box.width, h = box.height;
    if (w < MIN) w = MIN;
    if (h < MIN) h = MIN;
    if (x < bounds.x) { w -= (bounds.x - x); x = bounds.x; }
    if (y < bounds.y) { h -= (bounds.y - y); y = bounds.y; }
    if (x + w > bounds.x + bounds.width) w = bounds.x + bounds.width - x;
    if (y + h > bounds.y + bounds.height) h = bounds.y + bounds.height - y;
    if (w < MIN) w = MIN;
    if (h < MIN) h = MIN;
    return { x, y, width: w, height: h };
  }

  /** 加载图片；返回可绘制的 HTMLImageElement 或 null */
  private ensureImageLoaded(src: string): Promise<HTMLImageElement | null> {
    return new Promise((resolve) => {
      const im = new Image();
      im.crossOrigin = 'anonymous';
      im.onload = () => resolve(im);
      im.onerror = () => resolve(null);
      im.src = src;
      setTimeout(() => resolve(null), 8000);
    });
  }

  /**
   * 导入图片到画布。
   * - 异步加载原图（可能耗时数秒，尤其大图），加载完成后才创建 ImageShape 加入 shapes
   * - 返回 Promise：resolve 时机 = 原图 onload 或 onerror 触发后
   *   调用方可用 await 配合 UI 状态（如"图片加载中…"蒙层）给用户即时反馈
   * - opts.onLoad：保留为通用回调选项（resolve 触发时同步调用一次，目前 UI 层走 Promise）
   *
   * 模式：
   *  - 普通导入（不传 asBackground）：限制在 400x300 内
   *  - asBackground=true：作为可锁定背景图
   *     - 若传 displaySize（如来自富文本的 width/height），按其创建——保证"内外一致"
   *     - 否则降级为"撑满画布"（保留旧行为）
   */
  importImage(
    dataUrl: string,
    opts?: { asBackground?: boolean; displaySize?: { width: number; height: number }; onLoad?: () => void },
  ): Promise<void> {
    return new Promise((resolve) => {
      const img = new Image();
      // 允许跨域，用于 canvas.toDataURL 不被污染
      img.crossOrigin = 'anonymous';
      img.onload = () => {
        const imageShape = new ImageShape();
        imageShape.src = dataUrl;

        if (opts?.asBackground) {
          const canvasW = this.canvas.width / this._dpr;
          const canvasH = this.canvas.height / this._dpr;
          let w: number, h: number;
          if (opts.displaySize && opts.displaySize.width > 0) {
            // 来自富文本的图片：按富文本里看到的尺寸 —— 与外层保持一致
            w = opts.displaySize.width;
            if (opts.displaySize.height && opts.displaySize.height > 0) {
              // width/height 都有：直接用
              h = opts.displaySize.height;
            } else if (img.naturalWidth > 0) {
              // 只有 width（height 为 null：浏览器按图片原始比例算）：按图片比例算
              h = w * (img.naturalHeight / img.naturalWidth);
            } else {
              // 极端情况：naturalWidth 为 0（如无固有尺寸的 SVG）→ 既没有 height、
              // 也算不出宽高比，按注释意图降级撑满画布可视区域。
              //
              // 这里不能沿用下方 else 分支的 `img.naturalWidth * scale` 写法 ——
              // 本分支的前提恰是 naturalWidth <= 0，那样算出来恒为 0（图片不可见）。
              // 原实现 `Math.min(availW / w, availH / h, 1)` 里 h 尚未赋值，
              // NaN 会传导到 w/h 使尺寸全废（vue-tsc TS2454 报出的就是这个）。
              const padding = 20;
              w = Math.max(1, canvasW - padding * 2);
              h = Math.max(1, canvasH - padding * 2);
            }
          } else {
            // 无 displaySize（如下载模式 / 其他途径插入的图）：撑满画布可视区域，居中显示
            const padding = 20;
            const availW = canvasW - padding * 2;
            const availH = canvasH - padding * 2;
            const scale = Math.min(availW / img.naturalWidth, availH / img.naturalHeight, 1);
            w = img.naturalWidth * scale;
            h = img.naturalHeight * scale;
          }
          imageShape.x = (canvasW - w) / 2;
          imageShape.y = (canvasH - h) / 2;
          imageShape.width = w;
          imageShape.height = h;
          // 放到最底层
          imageShape.zIndex = -1;
          // 锁定，避免误操作移动背景
          imageShape.locked = true;
        } else {
          // 普通导入：限制在 400x300 内
          const maxW = 400, maxH = 300;
          let w = img.naturalWidth, h = img.naturalHeight;
          const scale = Math.min(1, maxW / w, maxH / h);
          w *= scale; h *= scale;
          imageShape.x = 50;
          imageShape.y = 50;
          imageShape.width = w;
          imageShape.height = h;
          imageShape.zIndex = this.shapes.length;
        }
        this.shapes.push(imageShape);
        this.saveState();
        this.render();
        opts?.onLoad?.();
        resolve();
      };
      img.onerror = () => {
        console.warn('图片加载失败：', dataUrl);
        opts?.onLoad?.();
        // 即使失败也要 resolve —— 让 UI 不至于永远卡在 loading
        resolve();
      };
      img.src = dataUrl;
    });
  }

  // ============================================================
  // 11g. 清除
  // ============================================================

  clearAll() {
    this.shapes = [];
    this.selectedShapes.clear();
    this.currentShape = null;
    this.saveState();
    this.render();
  }

  // ============================================================
  // 11h. 导出
  // ============================================================

  /** 导出为 PNG DataURL */
  exportToDataURL(): string {
    // 先完整渲染一次
    this.render();
    return this.canvas.toDataURL('image/png');
  }

  /** 导出为 Blob */
  exportToBlob(): Promise<Blob> {
    return new Promise((resolve) => {
      this.canvas.toBlob((blob) => {
        resolve(blob!);
      }, 'image/png');
    });
  }

  /**
   * 按指定"世界坐标区域"导出为 Blob（用于图片标注：只导出图片本身范围）。
   * @param bbox 世界坐标下的区域（不含 zoom/offset 影响）
   * @param outputScale 输出分辨率倍数（1=按 bbox 大小；>1=更清晰）
   */
  exportRegionToBlob(bbox: BoundingBox, outputScale = 2): Promise<Blob> {
    return new Promise((resolve) => {
      const off = document.createElement('canvas');
      off.width = Math.max(1, Math.round(bbox.width * outputScale));
      off.height = Math.max(1, Math.round(bbox.height * outputScale));
      const octx = off.getContext('2d')!;
      // 把世界坐标 bbox 映射到离屏 canvas 全画布
      octx.setTransform(outputScale, 0, 0, outputScale, -bbox.x * outputScale, -bbox.y * outputScale);

      // 按 z-index 绘制所有可见形状
      const sorted = [...this.shapes].sort((a, b) => a.zIndex - b.zIndex);
      for (const shape of sorted) {
        if (!shape.visible) continue;
        shape.draw(octx);
      }
      off.toBlob((blob) => { resolve(blob!); }, 'image/png');
    });
  }

  /**
   * 获取指定类型的 shape（用于外部查询背景图片等）
   */
  findFirstShape<T extends Shape>(predicate: (s: Shape) => s is T): T | null {
    for (const s of this.shapes) {
      if (predicate(s)) return s;
    }
    return null;
  }

  /**
   * 计算所有可见形状的联合 BoundingBox。
   * 用于导出时精确裁剪到内容边界（图片 + 编辑标注一起裁）。
   * @param padding 额外留白（世界坐标）
   */
  getContentBBox(padding = 0): BoundingBox | null {
    let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
    let hasAny = false;
    for (const s of this.shapes) {
      if (!s.visible) continue;
      const bb = s.getBoundingBox();
      if (bb.width <= 0 || bb.height <= 0) continue;
      if (bb.x < minX) minX = bb.x;
      if (bb.y < minY) minY = bb.y;
      if (bb.x + bb.width > maxX) maxX = bb.x + bb.width;
      if (bb.y + bb.height > maxY) maxY = bb.y + bb.height;
      hasAny = true;
    }
    if (!hasAny) return null;
    return {
      x: minX - padding,
      y: minY - padding,
      width: maxX - minX + padding * 2,
      height: maxY - minY + padding * 2,
    };
  }

  /** 导出为 JSON（便于二次编辑） */
  exportToJSON(): string {
    return JSON.stringify({
      version: 1,
      background: this.backgroundType,
      shapes: this.shapes.map(s => s.toJSON()),
    });
  }

  /** 从 JSON 导入 */
  importFromJSON(jsonStr: string) {
    try {
      const data = JSON.parse(jsonStr);
      if (data.version === 1) {
        this.backgroundType = data.background || 'blank';
        this.shapes = (data.shapes as ShapeJSON[]).map(shapeFromJSON).filter(Boolean) as Shape[];
        this.selectedShapes.clear();
        this.saveState();
        this.render();
      }
    } catch {
      console.warn('导入 JSON 失败');
    }
  }

  // ============================================================
  // 11i. 图层管理
  // ============================================================

  get shapeCount() { return this.shapes.length; }
  get canUndo() { return this.undoStack.length > 1; }
  get canRedo() { return this.redoStack.length > 0; }
  get hasSelection() { return this.selectedShapes.size > 0; }

  /** 销毁 */
  destroy() {
    if (this.rafId) cancelAnimationFrame(this.rafId);
  }
}
