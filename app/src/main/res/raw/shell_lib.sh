# Shizuku (shell 権限) で実行するスクリプトの共通部品。
CAM=com.nothing.camera

# --- カメラ -------------------------------------------------------------
focused() { dumpsys window 2>/dev/null | grep -q "mCurrentFocus=Window.* $CAM/"; }

# カメラが前面に来るまで待つ（最長 約6秒）。$1: 前面になった後に待つ秒数
# ※ プレビューが流れ始めても、シャッターを受け付けるとは限らない。
#    準備前に押したキーはカメラ側で無視されるので、撮れたかを確認して押し直す（shoot_photo など）。
wait_focus() {
  i=0
  while [ $i -lt 60 ]; do
    focused && break
    sleep 0.1
    i=$((i+1))
  done
  sleep "$1"
}

# カメラが動画を録画中か（CAMCORDER で録音しているか）
cam_rec() { dumpsys audio 2>/dev/null | sed -n '/RecordActivityMonitor/,/^$/p' | grep -q "CAMCORDER.*pack:$CAM"; }

# カメラ画面が一時的にフォーカスを失う（再初期化など）ことがあるので、戻るまで最大5秒待つ。
# 戻ったあとも少し置いてから押す（直後はまだ受け付けないことがある）。
press() {
  k=0
  while ! focused; do
    k=$((k+1)); [ $k -gt 50 ] && return 3
    sleep 0.1
  done
  [ $k -gt 0 ] && sleep 0.5
  input keyevent KEYCODE_CAMERA
}

# 保存済みの写真・動画の数（撮れたかの確認に使う）
DCIM=/sdcard/DCIM/Camera
shots() { ls $DCIM 2>/dev/null | wc -l; }

# 写真: 保存された枚数が増えるまで押し直す。
# 撮影後の保存に約3.5秒かかるので、押した後は6秒待ってから初めて「撮れていない」と判断する。
# （早く押し直すと、遅れて保存された1枚目と合わせて2枚撮れてしまう）
shoot_photo() {
  c0=$(shots)
  n=0
  while [ $n -lt 3 ]; do
    press || return 3
    j=0
    while [ $j -lt 30 ]; do
      sleep 0.2
      [ "$(shots)" != "$c0" ] && return 0
      j=$((j+1))
    done
    n=$((n+1))
  done
  return 4
}

# 動画の開始: 録画が始まるまで押し直す（最大6回）
start_video() {
  n=0
  while [ $n -lt 6 ]; do
    press || return 3
    j=0
    while [ $j -lt 8 ]; do
      sleep 0.25
      cam_rec && return 0
      j=$((j+1))
    done
    n=$((n+1))
  done
  return 4
}

# 動画の停止: 押した後も録画が続いていれば、1回だけ押し直す
stop_video() {
  press || return 3
  j=0
  while [ $j -lt 10 ]; do
    sleep 0.25
    cam_rec || return 0
    j=$((j+1))
  done
  press
}

# --- シャッター音の消音 ---------------------------------------------------
ENF='-AUDIO_STREAM_ENFORCED_AUDIBLE (id:'

mute_group() { dumpsys media.audio_policy 2>/dev/null | grep -m1 -o -- "$ENF [0-9]*" | grep -o '[0-9]*$'; }

mute_status() { dumpsys media.audio_policy 2>/dev/null | grep -A14 -- "$ENF $1)" | grep -E 'true|false'; }

# すでに消音されていれば何もしない。解除されているときだけかけ直す。
# （毎回「解除→消音」を実行すると、その隙間に停止音などが漏れるため）
ensure_mute() {
  P=$(dumpsys media.audio_policy 2>/dev/null)
  G=$(echo "$P" | grep -m1 -o -- "$ENF [0-9]*" | grep -o '[0-9]*$')
  [ -n "$G" ] || return 2
  if ! echo "$P" | grep -A14 -- "$ENF $G)" | grep -q '0002 : 00'; then
    cmd audio adj-group-volume $G UNMUTE >/dev/null
    cmd audio adj-group-volume $G MUTE >/dev/null
  fi
  return 0
}
