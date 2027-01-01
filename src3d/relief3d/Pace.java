package relief3d;

import arc.*;

import static mindustry.Vars.*;

/** 그리는 해상도(설정 r3d-scale). 자동이면 속도를 보고 단계를 오르내린다. 단추와 글자는 언제나 화면 해상도로 그린다. */
final class Pace{
    static final int auto = 45; private static final int[] steps = {100, 85, 75, 65, 55, 48}; private static final float low = 50f, high = 57f; //low보다 느리면 낮추고, high보다 빠른 채로 오래 있으면 올려 본다
    private int at = -1, from = -1; private float sum, was, calm, wait = 8f, rest; private int n, slow, judge; //from: 바꾸기 전 단계, was: 바꾸기 전 속도, judge: 바꾼 뒤 지켜볼 횟수, rest: 이만큼 쉰 뒤 다시 낮춰 본다

    /** 화면 해상도에 대한 비율 */
    float share(){
        int s = Core.settings.getInt("r3d-scale", 100); if(s != auto){ at = -1; return Math.min(s, 100) / 100f; }
        if(at < 0){ at = Math.min(Math.max(Core.settings.getInt("r3d-scale-step", 2), 0), steps.length - 1); from = -1; sum = calm = 0f; n = slow = judge = 0; } watch(); return steps[at] / 100f;
    }

    private void watch(){
        float d = Core.graphics.getDeltaTime(); if(d > 0.25f || state.isPaused()){ return; } sum += d; rest -= d; if(++n < 8 || sum < 0.75f) return; float fps = n / sum; sum = 0f; n = 0;
        if(judge > 0){ if(--judge > 0) return; //바꾼 결과를 본다
            if(at > from && fps < was * 1.06f){ go(from); rest = 30f; }              //낮춰도 빨라지지 않으면 그래픽칩 탓이 아니다. 화질만 잃으므로 되돌린다
            else if(at < from && fps < low + 2f){ go(from); wait = Math.min(wait * 2f, 300f); } //올렸더니 느려졌다. 다음에는 더 오래 기다렸다가 올려 본다
            from = -1; calm = 0f; return;
        }
        if(fps < low){ calm = 0f; if(++slow >= 2 && at < steps.length - 1 && rest <= 0f){ from = at; was = fps; judge = 3; slow = 0; go(at + 1); } }
        else{ slow = 0; calm = fps > high ? calm + 0.75f : 0f; if(calm > wait && at > 0){ from = at; was = fps; judge = 3; calm = 0f; go(at - 1); } }
    }
    private void go(int to){ at = to; Core.settings.put("r3d-scale-step", at); }
}
