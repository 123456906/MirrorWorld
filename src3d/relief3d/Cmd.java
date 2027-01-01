package relief3d;

import arc.graphics.*;

/** 가로챈 그리기 호출 하나. */
public class Cmd{
    public Texture tex; public float u, v, u2, v2;
    /** 중심과 축: 로컬 x(-w/2..w/2), y를 월드로 옮기는 2x2 행렬 */
    public float x, y, w, h, m00, m01, m10, m11;
    public float color, mix, layer;
    public int order;
    public Blending blend;
    public Reliefs.Entry e;           //그림 정보
    public boolean rect;              //사각 스프라이트로 해석됨
    static final int along = 1, round = 2, flat = 3; //방향을 지켜 세움, 통째로 카메라를 향함, 눕힘
    public int fan;                   //여러 조각으로 나뉜 다각형의 일부이면 세우는 법, 아니면 0
    public final float[] q = new float[24]; //rect가 아닐 때 원본 정점
}
