package com.teleportpretile.cache;

/** Reads the game cache's big-endian numbers from a file's bytes; running past the end throws. */
final class CacheBytes
{
	private final byte[] b;
	private int pos;

	CacheBytes(byte[] b)
	{
		this.b = b;
	}

	boolean hasMore()
	{
		return pos < b.length;
	}

	int u8()
	{
		check(1);
		return b[pos++] & 0xFF;
	}

	int u16()
	{
		check(2);
		int v = (b[pos] & 0xFF) << 8 | b[pos + 1] & 0xFF;
		pos += 2;
		return v;
	}

	/** A signed 16-bit number. */
	int s16()
	{
		return (short) u16();
	}

	int s32()
	{
		check(4);
		int v = (b[pos] & 0xFF) << 24 | (b[pos + 1] & 0xFF) << 16 | (b[pos + 2] & 0xFF) << 8 | b[pos + 3] & 0xFF;
		pos += 4;
		return v;
	}

	void skip(int n)
	{
		check(n);
		pos += n;
	}

	/** One byte under 128 is the number itself; otherwise two bytes, less 32768. */
	int smallOrShort()
	{
		check(1);
		return (b[pos] & 0xFF) < 128 ? u8() : u16() - 0x8000;
	}

	/** {@link #smallOrShort()} values added up while they are 32767 (the "more follows" value), then the last one. */
	int bigSum()
	{
		int sum = 0;
		int v = smallOrShort();
		while (v == 32767)
		{
			sum += 32767;
			v = smallOrShort();
		}
		return sum + v;
	}

	/** Steps over a zero-ended string. */
	void skipString()
	{
		while (u8() != 0)
		{
			// the text isn't needed
		}
	}

	private void check(int n)
	{
		if (pos + n > b.length)
		{
			throw new IllegalArgumentException("past the end of the cache file");
		}
	}
}
