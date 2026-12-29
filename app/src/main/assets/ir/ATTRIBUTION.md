# 内置开源声学脉冲响应（IR）来源与署名

本目录中的 5 个真实物理空间脉冲响应文件均源自英国约克大学开放声学脉冲响应库 **OpenAIR (Open Acoustic Impulse Response Library)**（https://www.openair.hosted.york.ac.uk/ / https://webfiles.york.ac.uk/OPENAIR/IRs/），遵循 **Creative Commons Attribution (CC BY 4.0)** 开源许可协议，经统一重采样至 48 kHz / 16-bit PCM 立体声、去除前导静音并做平滑淡出与响度预处理后内置：

1. `studio_control_room.wav`
   - 原始场地：Genesis 6 Studio Live Room (`genesis-6-studio-live-room-drum-set/b-format/ride_ir.wav`)
   - 处理：4 声道 First-Order Ambisonics B-Format 按 ORTF 立体声解码，截取 0.45s 紧凑吸音录音室反射。
2. `livehouse_stage.wav`
   - 原始场地：Dixon Studio Theatre, University of York (`dixon-studio-theatre-university-york/b-format/r1_rir_bformat.wav`)
   - 处理：4 声道 B-Format 按 ORTF 立体声解码，截取 0.85s 剧场近场混响。
3. `concert_hall.wav`
   - 原始场地：Usina del Arte Symphony Hall, Buenos Aires (`usina-del-arte-symphony-hall/stereo/usina_main_s1_p1.wav`)
   - 处理：原装立体声脉冲重采样至 48 kHz，保留 1.45s 交响音乐厅堂音。
4. `cathedral_space.wav`
   - 原始场地：York Minster (`york-minster/stereo/minster1_000_ortf_48k.wav`)
   - 处理：原装 ORTF 48 kHz 立体声脉冲，保留 1.85s 大教堂空灵余韵。
5. `binaural_3d_room.wav`
   - 原始场地：Lady Chapel, St. Albans Cathedral (`lady-chapel-st-albans-cathedral/stereo/stalbans_a_binaural.wav`)
   - 处理：真实双耳（Binaural）人头麦克风采集脉冲重采样至 48 kHz，保留 0.85s 立体双耳空间反射。
