"""Submit code to Qwen3-Coder 480B for review via Ollama API."""
import json
import sys
import urllib.request

API_URL = "http://10.10.20.219:11434/api/generate"

def review(prompt: str, label: str):
    body = json.dumps({
        "model": "qwen3-coder:480b-fullgpu",
        "prompt": prompt,
        "stream": False,
        "options": {"num_predict": 4096}
    }).encode()
    req = urllib.request.Request(API_URL, data=body, headers={"Content-Type": "application/json"})
    print(f"\n{'='*60}")
    print(f"REVIEW: {label}")
    print(f"{'='*60}")
    with urllib.request.urlopen(req, timeout=600) as resp:
        result = json.loads(resp.read())
        with open(f"reviews/{label.replace('/', '_').replace(' ', '_')}.txt", "w", encoding="utf-8") as f:
            f.write(result["response"])
            f.write(f"\n\n--- Stats: {result.get('eval_count', '?')} tokens in {result.get('eval_duration', 0)/1e9:.1f}s ---\n")
        print(f"Saved to reviews/{label.replace('/', '_').replace(' ', '_')}.txt")
    return result["response"]

if __name__ == "__main__":
    label = sys.argv[1] if len(sys.argv) > 1 else "unnamed"
    prompt = sys.stdin.read()
    review(prompt, label)
