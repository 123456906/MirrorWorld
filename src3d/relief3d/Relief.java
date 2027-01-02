package relief3d;

/** 스프라이트 하나의 입체 메시. 좌표는 픽셀(왼쪽 위 원점), 높이는 유닛. */
public class Relief{
    public final String name; public final int w, h, gw, gh;
    public final byte[] grid; //4px 칸의 윗면 높이(0.05 단위)
    private Pack src; //정점과 번호. 그래픽 메모리에 올리고 나면 버린다
    public int buffer, count, lodBuffer, lodCount;
    public int index, lodIndex; //정점 번호 버퍼(16비트)
    /** 먼 거리와 그림자에 쓰는 단순 메시(lod.bin). 단계마다 허용한 오차(유닛)는 lods.py의 ERR과 같다. */
    public static final float[] ERR = {0.12f, 0.30f, 0.80f};
    public int slim, slimIndex; public final int[] from = new int[ERR.length], len = new int[ERR.length]; public boolean steps; private Pack few;
    public void steps(Pack p){ few = p; steps = true; }
    public float top; //대표 윗면 높이
    public float seat = 2f; //다른 부품 위에 얹힐 때 받침면에서 드러날 높이의 기준
    public final boolean outline, bottom, baked;
    public arc.graphics.g2d.TextureRegion region; //그릴 때 쓰는 원본 그림
    public arc.graphics.g2d.TextureRegion normal; //정밀 변환된 메시의 노멀 그림(없으면 null)
    public Relief glass; public float edge = Float.NaN; //딸린 유리판, 유리판의 가장 낮은 높이
    public boolean solid; public float peak; //solid: 몸통까지 포함한 재해석 형태(바닥이 0), peak: 가장 높은 곳
    public float rock = -1f; //바위 재질 번호(-1이면 바위가 아님)
    public float cutAt = Float.NaN; //꼭지를 자른 받침이면 자른 높이
    public boolean head; //head: 포탑 머리와 회전체. 밑면이 0이고 높이와 두께가 형태에 들어 있다. 윗면은 tops.txt의 값에 맞춘다
    public float mouth = Float.NaN; //원본 그림에서 뚫린 자리가 가운데에서 얼마나 먼 곳까지 있는지(반너비에 대한 비율). 없으면 NaN
    public float window = Float.NaN; //몸통에 뚫린 창의 높이(게임 단위, 배율 100% 기준). 창이 없으면 NaN
    public boolean asm; public int dense = 1; //asm: 부품을 조립한 모델(그림은 펼친 것, 방향은 정점). dense: 원본 한 픽셀에 대한 그림의 배율
    public float low = 1f; //제 이름으로 높이의 비율을 적어 둔 건물(지뢰). 짓기 전 미리보기도 같은 높이로 그린다
    public boolean unit; //unit: 조립한 유닛 부품. 땅(나는 유닛은 떠 있는 높이)에서 잰 높이가 형태에 들어 있다
    public boolean hang; //hang: 벽 위에 걸쳐 두는 뼈대(높이와 두께가 형태에 들어 있다)
    public Relief[] side; public Relief gateIn, gateOut; public float floor; //화물 건물: 네 변(오른쪽, 위, 왼쪽, 아래)과, 문이 열린 변(들어오는 문은 왼쪽, 나가는 문은 오른쪽 기준)
    public boolean whole; //땅에 서 있는 온전한 입체(나무, 덤불, 결정, 궤도): 몸통을 늘리지 않고 통째로 키운다
    public boolean loop; //고리로 말아 돌리는 궤도 띠
    public boolean plainModel; //Flats 运行时生成的方块体（顶点高度单位已是格）
    public Relief ring; //몸통과 따로 오르내리는 고리(위상 컨베이어와 위상 파이프)
    public Relief crown; //숲 안쪽에 서서 윗부분만 보일 때 쓰는 메시
    public Pack far; //멀리서 쓰는 단순한 메시(없으면 상자)
    public boolean fine(){ return normal != null; }

    /** 중심에서 본 방향에 따라 네 변으로 나눈다. 빈 쪽은 null */
    public Relief[] quarters(){
        Relief[] out = new Relief[4];
        for(int k = 0; k < 4; k++){ Pack p = src.side(k, w, h); if(p == null) continue; Relief q = out[k] = new Relief(name + "@" + k, w, h, gw, gh, grid, p); q.solid = true; q.asm = asm; q.dense = dense; q.region = region; q.normal = normal; }
        return out;
    }
    /** 높이 z에서 몸통 안에 들어가는 네모의 크기 비율. 뚫린 곳은 건너뛴다. */
    public float fit(float z){
        for(float f = 1f; f > 0.3f; f -= 0.05f){
            boolean ok = true; int n = 0;
            for(int i = 0; i < 36 && ok; i++){ float t = i % 9 / 4f - 1f, x = i < 9 ? -1f : i < 18 ? 1f : t, y = i < 18 ? t : i < 27 ? -1f : 1f, v = at((x * f * 0.98f + 1f) * w / 2f, (y * f * 0.98f + 1f) * h / 2f); if(v > 0f){ n++; if(v < z) ok = false; } }
            if(ok && n > 3) return f;
        }
        return 0.3f;
    }
    public static int quarter(float x, float y){ return Math.abs(x) >= Math.abs(y) ? (x > 0f ? 0 : 2) : y > 0f ? 1 : 3; }

    public Relief(String name, int w, int h, int gw, int gh, byte[] grid, Pack src){
        this.name = name; this.w = w; this.h = h; this.gw = gw; this.gh = gh; this.grid = grid; this.src = src;
        outline = name.endsWith("-outline"); bottom = name.endsWith("-bottom"); baked = src != null;
        int n = 0; float s = 0;
        for(byte b : grid) if(b != 0){ s += (b & 0xff) * 0.05f; n++; peak = Math.max(peak, (b & 0xff) * 0.05f); }
        top = n == 0 ? 2f : s / n;
        int[] hist = new int[256]; for(byte b : grid) if(b != 0) hist[b & 0xff]++; int acc = 0; for(int i = 0; i < 256; i++){ acc += hist[i]; if(acc * 2 >= n && n > 0){ seat = Math.min(2f, i * 0.05f); break; } }
    }

    /** 변환 결과가 없는 스프라이트(다른 모드 등)용 상자. */
    public static Relief box(String name, int w, int h){
        int gw = (w + 3) / 4, gh = (h + 3) / 4; byte[] g = new byte[gw * gh]; java.util.Arrays.fill(g, (byte)40);
        return new Relief(name, w, h, gw, gh, g, null);
    }

    /** 머리에 덮이는 받침의 꼭지를 높이 z(형태 단위)에서 자른 복사본. 그래픽 메모리에 올리기 전에 만들어야 한다. */
    public Relief cut(float z){
        if(src == null) return this;
        byte[] g = grid.clone(); int m = (int)(z / 0.05f); for(int i = 0; i < g.length; i++) if((g[i] & 0xff) > m) g[i] = (byte)m;
        Relief r = new Relief(name, w, h, gw, gh, g, src.lid(z)); r.solid = solid; r.asm = asm; r.dense = dense; r.region = region; r.normal = normal; r.cutAt = z; return r;
    }

    private float reach = -1f, leanX = Float.NaN, leanY;
    /** 채워진 자리의 무게중심이 그림 가운데에서 치우친 정도(게임 단위). 한쪽으로 뻗은 부품이 어느 쪽을 보는지 알려 준다. */
    public float leanX(){ if(Float.isNaN(leanX)){ leanX = leanY = 0f; int n = 0; for(int y = 0; y < gh; y++) for(int x = 0; x < gw; x++) if(grid[y * gw + x] != 0){ n++; leanX += x * 4f + 2f - w / 2f; leanY += h / 2f - y * 4f - 2f; } if(n > 0){ leanX *= 0.25f / n; leanY *= 0.25f / n; } } return leanX; }
    public float leanY(){ leanX(); return leanY; }
    /** 그림에서 채워진 자리가 가운데에서 가장 멀리 뻗은 거리(게임 단위). */
    public float reach(){
        if(reach < 0f){ reach = 0f; for(int y = 0; y < gh; y++) for(int x = 0; x < gw; x++) if(grid[y * gw + x] != 0) reach = Math.max(reach, Math.max(Math.abs(x * 4f + 2f - w / 2f), Math.abs(y * 4f + 2f - h / 2f)) + 2f); reach *= 0.25f; }
        return reach;
    }

    public float at(float px, float py){
        int x = (int)(px / 4f), y = (int)(py / 4f);
        return px < 0 || py < 0 || x >= gw || y >= gh ? 0f : (grid[y * gw + x] & 0xff) * 0.05f;
    }

    public void upload(){
        if(steps && slim == 0){ int[] m = few.upload(); slim = m[0]; slimIndex = m[1]; for(int k = 0, t = 0; k < ERR.length; t += len[k++]){ from[k] = t * 2; len[k] = few.marks[k]; } few = null; }
        if(lodBuffer != 0) return;
        if(src != null){ int[] m = src.upload(); buffer = m[0]; index = m[1]; count = m[2]; }
        if(far == null && whole && src != null){ lodBuffer = buffer; lodIndex = index; lodCount = count; }else{ int[] m = far != null ? far.upload() : Pack.box(w, h, top); lodBuffer = m[0]; lodIndex = m[1]; lodCount = m[2]; if(src == null){ buffer = lodBuffer; index = lodIndex; count = lodCount; } }
        src = null;
    }
    /** 다른 메시의 멀리서 쓰는 모양으로 넘겨줄 정점. */
    Pack vertices(){ return src; }
}
