package com.shengqiong.glow.direct;

/**
 * 响投直通音频接口 v1 的公开常量。
 *
 * <p>第三方音乐 App 通过本机回环地址把解码后的 PCM 写入投送管线：
 * 先 {@code GET /v1/hello} 握手，再用 {@code POST /v1/metadata} 上报曲目信息，
 * 随后 {@code POST /v1/stream} 持续写入 PCM，遥控事件通过 {@code GET /v1/events} 轮询，
 * 结束时调用 {@code POST /v1/stop} 或直接断开流连接。</p>
 *
 * <p>音频固定为 44.1 kHz、16-bit、双声道、小端序，左声道在前，每帧 4 字节；
 * 格式不符时服务端返回 415。同一时间只接受一条音频流。</p>
 */
public final class DirectAudioApi {

    /** 接口版本，出现在 /v1/hello 的 {@code api} 字段。 */
    public static final int VERSION = 1;

    /** 直通服务监听端口。 */
    public static final int PORT = 47830;

    /** 直通服务监听地址，仅绑定回环。 */
    public static final String HOST = "127.0.0.1";

    /** 采样率，单位 Hz。 */
    public static final int SAMPLE_RATE = 44100;

    /** 声道数。 */
    public static final int CHANNELS = 2;

    /** 采样格式标识。 */
    public static final String FORMAT = "pcm_s16le";

    /** 每帧字节数，等于声道数乘以 16-bit 采样宽度。 */
    public static final int BYTES_PER_FRAME = 4;

    /** /v1/stream 请求必须携带的 Content-Type。 */
    public static final String CONTENT_TYPE = "audio/L16;rate=44100;channels=2";

    private DirectAudioApi() {
    }

    /** 返回直通服务根地址，形如 {@code http://127.0.0.1:47830}。 */
    public static String baseUrl() {
        return "http://" + HOST + ":" + PORT;
    }
}
