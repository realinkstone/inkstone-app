package moe.boundless.kmp.reader.curl

/**
 * The page curl as an AGSL shader, line for line the Flutter `page_curl.frag`: a page rolling over a cylinder whose axis is the fold line.
 * Every length is in the pixels of the sheet picture, which is also the view's pixels. [box] is the page itself inside the picture: only
 * it rolls, and the backdrop around it stays put.
 */
internal object CurlShader {
    const val SOURCE: String = """
uniform shader page;
uniform float2 size;
uniform float4 box;
uniform float2 dir;
uniform float fold;
uniform float radius;
uniform float bleed;
uniform float shadow;
uniform float3 paper;

const float PI = 3.14159265359;

bool inPage(float2 p) {
  return p.x >= box.x && p.y >= box.y && p.x <= box.z && p.y <= box.w;
}

float rollLight(float u) {
  float rise = 0.88 + 0.2 * sin(1.5707963 * min(u / 0.6, 1.0));
  return rise * (1.0 - 0.42 * smoothstep(0.6, 1.0, u));
}

half4 frontAt(float2 p) {
  return page.eval(clamp(p, float2(0.5), size - float2(0.5)));
}

half3 backAt(float2 p) {
  half4 c = frontAt(p);
  half ink = dot(c.rgb, half3(0.299, 0.587, 0.114));
  return half3(paper) * (1.0 - bleed * (1.0 - ink));
}

half4 main(float2 frag) {
  float r = radius;
  float d = dot(frag, dir) - fold;

  if (d < 0.0) {
    float s = PI * r - d;
    float2 src = frag + (s - d) * dir;
    if (inPage(src)) {
      float light = 0.88 + 0.12 * clamp(-d / (r * 2.5), 0.0, 1.0);
      return half4(backAt(src) * light, 1.0);
    }
    half4 front = frontAt(frag);
    if (!inPage(frag)) return front;
    float shade = 1.0 - 0.18 * (1.0 - clamp(-d / (r * 1.4), 0.0, 1.0));
    return half4(front.rgb * shade, front.a);
  }

  if (d <= r) {
    float a2 = PI - asin(d / r);
    float2 src2 = frag + (r * a2 - d) * dir;
    if (inPage(src2)) {
      return half4(backAt(src2) * rollLight(d / r), 1.0);
    }
    float a1 = asin(d / r);
    float2 src1 = frag + (r * a1 - d) * dir;
    if (inPage(src1)) {
      half4 front = frontAt(src1);
      float shade = 1.0 - 0.45 * pow(a1 / (PI * 0.5), 1.6);
      return half4(front.rgb * shade, front.a);
    }
  }

  float t = clamp((d - r) / (r * 2.4), 0.0, 1.0);
  float alpha = 0.42 * (1.0 - t) * (1.0 - t) * shadow;
  return half4(0.0, 0.0, 0.0, alpha);
}
"""

    /**
     * A spread turning at its spine, after the Flutter `page_curl_spine.frag`: one leaf rolls over its fold toward the spine and its back
     * shows the page after it. [a] is a picture of the spread the leaf is on and [u] one of the spread it turns to, both the size of the
     * view. The leaf is the page itself (leaf = left, top, right, bottom) and never the backdrop around it; the rest of [a] stays, shadowed
     * past the turned over edge; where the leaf has lifted the shader is clear, so the live pager shows.
     */
    const val SPINE_SOURCE: String = """
uniform shader a;
uniform shader u;
uniform float2 size;
uniform float spine;
uniform float4 leaf;
uniform float2 dir;
uniform float fold;
uniform float radius;
uniform float bleed;
uniform float shadow;

const float PI = 3.14159265359;

bool inLeaf(float2 p) {
  return p.x >= leaf.x && p.x <= leaf.z && p.y >= leaf.y && p.y <= leaf.w;
}

float leafDist(float2 p) {
  float2 ext = 0.5 * float2(leaf.z - leaf.x, leaf.w - leaf.y);
  float2 q = abs(p - 0.5 * float2(leaf.x + leaf.z, leaf.y + leaf.w)) - ext;
  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0);
}

float rollLight(float u) {
  float rise = 0.88 + 0.2 * sin(1.5707963 * min(u / 0.6, 1.0));
  return rise * (1.0 - 0.42 * smoothstep(0.6, 1.0, u));
}

half4 frontAt(float2 p) {
  return a.eval(clamp(p, float2(0.5), size - float2(0.5)));
}

half3 backAt(float2 p, float light) {
  float2 m = float2(2.0 * spine - p.x, p.y);
  half3 verso = u.eval(clamp(m, float2(0.5), size - float2(0.5))).rgb;
  half ink = dot(frontAt(p).rgb, half3(0.299, 0.587, 0.114));
  return verso * (1.0 - bleed * (1.0 - ink)) * light;
}

half4 main(float2 frag) {
  float r = radius;
  float rr = max(r, 0.001);
  float d = dot(frag, dir) - fold;
  float reach = max(2.4 * r, 0.03 * size.x);

  if (d < 0.0) {
    float2 src = frag + (PI * r - 2.0 * d) * dir;
    if (inLeaf(src)) {
      float light = 0.88 + 0.12 * clamp(-d / (2.5 * rr), 0.0, 1.0);
      return half4(backAt(src, light), 1.0);
    }
    // The lifted paper throws a soft shadow past its edge, on the leaf's own page and on the half that stays.
    float edge = 1.0 - clamp(leafDist(src) / reach, 0.0, 1.0);
    float lift = 1.0 - 0.3 * shadow * edge * edge;
    if (inLeaf(frag)) {
      half4 front = frontAt(frag);
      float shade = 1.0 - 0.18 * (1.0 - clamp(-d / (1.4 * rr), 0.0, 1.0));
      return half4(front.rgb * shade * lift, front.a);
    }
    half4 stays = frontAt(frag);
    return half4(stays.rgb * lift, 1.0);
  }

  if (r > 0.001 && d <= r) {
    float a2 = PI - asin(d / r);
    float2 src2 = frag + (r * a2 - d) * dir;
    if (inLeaf(src2)) {
      return half4(backAt(src2, rollLight(d / r)), 1.0);
    }
    float a1 = asin(d / r);
    float2 src1 = frag + (r * a1 - d) * dir;
    if (inLeaf(src1)) {
      half4 front = frontAt(src1);
      float shade = 1.0 - 0.45 * pow(a1 / (PI * 0.5), 1.6);
      return half4(front.rgb * shade, front.a);
    }
  }

  float t = clamp((d - r) / reach, 0.0, 1.0);
  float alpha = 0.42 * (1.0 - t) * (1.0 - t) * shadow;
  return half4(0.0, 0.0, 0.0, alpha);
}
"""
}
