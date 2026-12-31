`frames.h264`: 12 pictures, 96×64, 10 per second, H.264 baseline with a
frame marker (AUD) before each picture and a full picture every 6. Made with:

    ffmpeg -f lavfi -i testsrc2=size=96x64:rate=10 -frames:v 12 -c:v libx264 \
      -profile:v baseline -pix_fmt yuv420p -g 6 -bf 0 \
      -x264-params aud=1:keyint=6:min-keyint=6:scenecut=0 -f h264 frames.h264
