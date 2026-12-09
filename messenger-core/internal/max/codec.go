package max

import (
	"bytes"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"math"
	"strconv"
)

const frameHeaderLen = 10

func encodeBinaryFrame(cmd uint8, seq int16, opcode int16, payload any) ([]byte, error) {
	var body []byte
	if payload != nil {
		// Normalize any struct/map via JSON -> generic Go types -> MessagePack
		rawJSON, err := json.Marshal(payload)
		if err != nil {
			return nil, err
		}
		dec := json.NewDecoder(bytes.NewReader(rawJSON))
		dec.UseNumber()
		var generic any
		if err := dec.Decode(&generic); err != nil {
			return nil, err
		}
		var buf bytes.Buffer
		if err := mpEncode(&buf, generic); err != nil {
			return nil, err
		}
		body = buf.Bytes()
	}

	out := make([]byte, frameHeaderLen+len(body))
	out[0] = 10 // proto version 10 (binary msgpack)
	out[1] = cmd
	binary.BigEndian.PutUint16(out[2:4], uint16(seq))
	binary.BigEndian.PutUint16(out[4:6], uint16(opcode))
	out[6] = 0 // uncompressed
	n := len(body)
	out[7] = byte((n >> 16) & 0xFF)
	out[8] = byte((n >> 8) & 0xFF)
	out[9] = byte(n & 0xFF)
	copy(out[frameHeaderLen:], body)
	return out, nil
}

func decodeBinaryFrame(data []byte) (wsFrame, error) {
	if len(data) < frameHeaderLen {
		return wsFrame{}, fmt.Errorf("frame too short: %d", len(data))
	}
	ver := int(data[0])
	cmd := int(data[1])
	seq := int64(int16(binary.BigEndian.Uint16(data[2:4])))
	opcode := int(int16(binary.BigEndian.Uint16(data[4:6])))
	compFactor := int(data[6])
	payloadLen := (int(data[7]) << 16) | (int(data[8]) << 8) | int(data[9])

	frame := wsFrame{
		Ver:    ver,
		Cmd:    cmd,
		Seq:    seq,
		Opcode: opcode,
	}
	if payloadLen == 0 {
		frame.Payload = json.RawMessage("{}")
		return frame, nil
	}
	if len(data) < frameHeaderLen+payloadLen {
		return wsFrame{}, fmt.Errorf("payload truncated: want %d, got %d", payloadLen, len(data)-frameHeaderLen)
	}

	rawPayload := data[frameHeaderLen : frameHeaderLen+payloadLen]
	if compFactor > 0 {
		decompressed, err := lz4BlockDecompress(rawPayload, payloadLen*compFactor+64)
		if err != nil {
			return wsFrame{}, fmt.Errorf("lz4 decompress: %w", err)
		}
		rawPayload = decompressed
	}

	r := &mpReader{b: rawPayload}
	val, err := r.readVal()
	if err != nil {
		return wsFrame{}, fmt.Errorf("msgpack decode: %w", err)
	}
	jsonBytes, err := json.Marshal(val)
	if err != nil {
		return wsFrame{}, fmt.Errorf("json re-encode: %w", err)
	}
	frame.Payload = jsonBytes
	return frame, nil
}

// --- Minimal LZ4 block decompressor ---

func lz4BlockDecompress(src []byte, maxOut int) ([]byte, error) {
	if maxOut < len(src)*2 {
		maxOut = len(src) * 2
	}
	dst := make([]byte, 0, maxOut)
	i := 0
	for i < len(src) {
		token := src[i]
		i++

		litLen := int(token >> 4)
		if litLen == 15 {
			for {
				if i >= len(src) {
					return nil, fmt.Errorf("unexpected EOF in literal length")
				}
				b := src[i]
				i++
				litLen += int(b)
				if b != 255 {
					break
				}
			}
		}
		if i+litLen > len(src) {
			return nil, fmt.Errorf("literal out of bounds")
		}
		dst = append(dst, src[i:i+litLen]...)
		i += litLen
		if i >= len(src) {
			break
		}

		if i+2 > len(src) {
			return nil, fmt.Errorf("unexpected EOF in match offset")
		}
		offset := int(src[i]) | (int(src[i+1]) << 8)
		i += 2
		if offset == 0 || offset > len(dst) {
			return nil, fmt.Errorf("invalid match offset %d (dst=%d)", offset, len(dst))
		}

		matchLen := int(token&0x0F) + 4
		if (token & 0x0F) == 15 {
			for {
				if i >= len(src) {
					return nil, fmt.Errorf("unexpected EOF in match length")
				}
				b := src[i]
				i++
				matchLen += int(b)
				if b != 255 {
					break
				}
			}
		}
		start := len(dst) - offset
		for k := 0; k < matchLen; k++ {
			dst = append(dst, dst[start+k])
		}
	}
	return dst, nil
}

// --- Minimal MessagePack encoder ---

func mpEncode(buf *bytes.Buffer, v any) error {
	switch x := v.(type) {
	case nil:
		buf.WriteByte(0xc0)
	case bool:
		if x {
			buf.WriteByte(0xc3)
		} else {
			buf.WriteByte(0xc2)
		}
	case json.Number:
		if iv, err := x.Int64(); err == nil {
			mpEncodeInt(buf, iv)
		} else if fv, err := x.Float64(); err == nil {
			buf.WriteByte(0xcb)
			var tmp [8]byte
			binary.BigEndian.PutUint64(tmp[:], math.Float64bits(fv))
			buf.Write(tmp[:])
		} else {
			return err
		}
	case int64:
		mpEncodeInt(buf, x)
	case float64:
		buf.WriteByte(0xcb)
		var tmp [8]byte
		binary.BigEndian.PutUint64(tmp[:], math.Float64bits(x))
		buf.Write(tmp[:])
	case string:
		n := len(x)
		switch {
		case n < 32:
			buf.WriteByte(byte(0xa0 | n))
		case n <= 0xff:
			buf.Write([]byte{0xd9, byte(n)})
		case n <= 0xffff:
			buf.Write([]byte{0xda, byte(n >> 8), byte(n)})
		default:
			var tmp [5]byte
			tmp[0] = 0xdb
			binary.BigEndian.PutUint32(tmp[1:], uint32(n))
			buf.Write(tmp[:])
		}
		buf.WriteString(x)
	case []any:
		n := len(x)
		switch {
		case n < 16:
			buf.WriteByte(byte(0x90 | n))
		case n <= 0xffff:
			buf.Write([]byte{0xdc, byte(n >> 8), byte(n)})
		default:
			var tmp [5]byte
			tmp[0] = 0xdd
			binary.BigEndian.PutUint32(tmp[1:], uint32(n))
			buf.Write(tmp[:])
		}
		for _, elem := range x {
			if err := mpEncode(buf, elem); err != nil {
				return err
			}
		}
	case map[string]any:
		n := len(x)
		switch {
		case n < 16:
			buf.WriteByte(byte(0x80 | n))
		case n <= 0xffff:
			buf.Write([]byte{0xde, byte(n >> 8), byte(n)})
		default:
			var tmp [5]byte
			tmp[0] = 0xdf
			binary.BigEndian.PutUint32(tmp[1:], uint32(n))
			buf.Write(tmp[:])
		}
		for k, val := range x {
			if err := mpEncode(buf, k); err != nil {
				return err
			}
			if err := mpEncode(buf, val); err != nil {
				return err
			}
		}
	default:
		return fmt.Errorf("unsupported msgpack type %T", v)
	}
	return nil
}

func mpEncodeInt(buf *bytes.Buffer, v int64) {
	switch {
	case v >= 0 && v <= 127:
		buf.WriteByte(byte(v))
	case v < 0 && v >= -32:
		buf.WriteByte(byte(v))
	case v >= 0 && v <= 0xff:
		buf.Write([]byte{0xcc, byte(v)})
	case v >= 0 && v <= 0xffff:
		buf.Write([]byte{0xcd, byte(v >> 8), byte(v)})
	case v >= 0 && v <= 0xffffffff:
		var tmp [5]byte
		tmp[0] = 0xce
		binary.BigEndian.PutUint32(tmp[1:], uint32(v))
		buf.Write(tmp[:])
	case v >= 0:
		var tmp [9]byte
		tmp[0] = 0xcf
		binary.BigEndian.PutUint64(tmp[1:], uint64(v))
		buf.Write(tmp[:])
	case v >= -128:
		buf.Write([]byte{0xd0, byte(int8(v))})
	case v >= -32768:
		var tmp [3]byte
		tmp[0] = 0xd1
		binary.BigEndian.PutUint16(tmp[1:], uint16(int16(v)))
		buf.Write(tmp[:])
	case v >= -2147483648:
		var tmp [5]byte
		tmp[0] = 0xd2
		binary.BigEndian.PutUint32(tmp[1:], uint32(int32(v)))
		buf.Write(tmp[:])
	default:
		var tmp [9]byte
		tmp[0] = 0xd3
		binary.BigEndian.PutUint64(tmp[1:], uint64(v))
		buf.Write(tmp[:])
	}
}

// --- Minimal MessagePack decoder ---

type mpReader struct {
	b   []byte
	pos int
}

func (r *mpReader) readByte() (byte, error) {
	if r.pos >= len(r.b) {
		return 0, fmt.Errorf("unexpected EOF")
	}
	c := r.b[r.pos]
	r.pos++
	return c, nil
}

func (r *mpReader) readN(n int) ([]byte, error) {
	if r.pos+n > len(r.b) {
		return nil, fmt.Errorf("unexpected EOF reading %d bytes", n)
	}
	s := r.b[r.pos : r.pos+n]
	r.pos += n
	return s, nil
}

func (r *mpReader) readVal() (any, error) {
	tag, err := r.readByte()
	if err != nil {
		return nil, err
	}
	switch {
	case tag <= 0x7f:
		return int64(tag), nil
	case tag >= 0xe0:
		return int64(int8(tag)), nil
	case tag >= 0xa0 && tag <= 0xbf:
		b, err := r.readN(int(tag & 0x1f))
		return string(b), err
	case tag >= 0x90 && tag <= 0x9f:
		return r.readArray(int(tag & 0x0f))
	case tag >= 0x80 && tag <= 0x8f:
		return r.readMap(int(tag & 0x0f))
	}

	switch tag {
	case 0xc0:
		return nil, nil
	case 0xc2:
		return false, nil
	case 0xc3:
		return true, nil
	case 0xc4:
		n, err := r.readByte()
		if err != nil {
			return nil, err
		}
		return r.readN(int(n))
	case 0xc5:
		b, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		return r.readN(int(binary.BigEndian.Uint16(b)))
	case 0xc6:
		b, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return r.readN(int(binary.BigEndian.Uint32(b)))
	case 0xca:
		b, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return float64(math.Float32frombits(binary.BigEndian.Uint32(b))), nil
	case 0xcb:
		b, err := r.readN(8)
		if err != nil {
			return nil, err
		}
		return math.Float64frombits(binary.BigEndian.Uint64(b)), nil
	case 0xcc:
		b, err := r.readByte()
		return uint64(b), err
	case 0xcd:
		b, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		return uint64(binary.BigEndian.Uint16(b)), nil
	case 0xce:
		b, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return uint64(binary.BigEndian.Uint32(b)), nil
	case 0xcf:
		b, err := r.readN(8)
		if err != nil {
			return nil, err
		}
		return binary.BigEndian.Uint64(b), nil
	case 0xd0:
		b, err := r.readByte()
		return int64(int8(b)), err
	case 0xd1:
		b, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		return int64(int16(binary.BigEndian.Uint16(b))), nil
	case 0xd2:
		b, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return int64(int32(binary.BigEndian.Uint32(b))), nil
	case 0xd3:
		b, err := r.readN(8)
		if err != nil {
			return nil, err
		}
		return int64(binary.BigEndian.Uint64(b)), nil
	case 0xd9:
		n, err := r.readByte()
		if err != nil {
			return nil, err
		}
		b, err := r.readN(int(n))
		return string(b), err
	case 0xda:
		nb, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		b, err := r.readN(int(binary.BigEndian.Uint16(nb)))
		return string(b), err
	case 0xdb:
		nb, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		b, err := r.readN(int(binary.BigEndian.Uint32(nb)))
		return string(b), err
	case 0xdc:
		nb, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		return r.readArray(int(binary.BigEndian.Uint16(nb)))
	case 0xdd:
		nb, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return r.readArray(int(binary.BigEndian.Uint32(nb)))
	case 0xde:
		nb, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		return r.readMap(int(binary.BigEndian.Uint16(nb)))
	case 0xdf:
		nb, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return r.readMap(int(binary.BigEndian.Uint32(nb)))
	// Fixext / ext types (type 1 = nested MessagePack int64 used by MAX for IDs)
	case 0xd4:
		return r.readExt(1)
	case 0xd5:
		return r.readExt(2)
	case 0xd6:
		return r.readExt(4)
	case 0xd7:
		return r.readExt(8)
	case 0xd8:
		return r.readExt(16)
	case 0xc7:
		n, err := r.readByte()
		if err != nil {
			return nil, err
		}
		return r.readExt(int(n))
	case 0xc8:
		nb, err := r.readN(2)
		if err != nil {
			return nil, err
		}
		return r.readExt(int(binary.BigEndian.Uint16(nb)))
	case 0xc9:
		nb, err := r.readN(4)
		if err != nil {
			return nil, err
		}
		return r.readExt(int(binary.BigEndian.Uint32(nb)))
	default:
		return nil, fmt.Errorf("unknown msgpack tag 0x%02x", tag)
	}
}

func (r *mpReader) readExt(dataLen int) (any, error) {
	extType, err := r.readByte()
	if err != nil {
		return nil, err
	}
	payload, err := r.readN(dataLen)
	if err != nil {
		return nil, err
	}
	if int8(extType) == 1 {
		inner := &mpReader{b: payload}
		return inner.readVal()
	}
	return nil, nil
}

func (r *mpReader) readArray(n int) ([]any, error) {
	arr := make([]any, 0, n)
	for i := 0; i < n; i++ {
		v, err := r.readVal()
		if err != nil {
			return nil, err
		}
		arr = append(arr, v)
	}
	return arr, nil
}

func (r *mpReader) readMap(n int) (map[string]any, error) {
	m := make(map[string]any, n)
	for i := 0; i < n; i++ {
		k, err := r.readVal()
		if err != nil {
			return nil, err
		}
		v, err := r.readVal()
		if err != nil {
			return nil, err
		}
		var ks string
		switch kv := k.(type) {
		case string:
			ks = kv
		case int64:
			ks = strconv.FormatInt(kv, 10)
		case uint64:
			ks = strconv.FormatUint(kv, 10)
		default:
			ks = fmt.Sprint(kv)
		}
		m[ks] = v
	}
	return m, nil
}
