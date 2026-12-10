package com.dincer552.zeroclawmobile.core.ssh

import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.pkcs.PKCSException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.Security

/**
 * Keys below are throwaway test fixtures generated for this test class only;
 * they protect nothing. The encrypted key's passphrase is "testpass123".
 */
class PrivateKeyParserTest {

    @Before
    fun setUp() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    @Test
    fun parsesUnencryptedPkcs8PemAndReturnsOriginalBytes() {
        val bytes = RSA_PEM.toByteArray(Charsets.UTF_8)
        assertArrayEquals(bytes, PrivateKeyParser.parse(bytes))
    }

    @Test
    fun parsesOpenSshPrivateKeyAndReturnsOriginalBytes() {
        val bytes = OPENSSH_PEM.toByteArray(Charsets.UTF_8)
        assertArrayEquals(bytes, PrivateKeyParser.parse(bytes))
    }

    @Test
    fun rejectsGarbageInput() {
        assertThrows(IllegalArgumentException::class.java) {
            PrivateKeyParser.parse("garbage".toByteArray())
        }
    }

    @Test
    fun rejectsEmptyInput() {
        assertThrows(IllegalArgumentException::class.java) {
            PrivateKeyParser.parse(ByteArray(0))
        }
    }

    @Test
    fun encryptedKeyWithoutPassphraseIsRejected() {
        val bytes = ENCRYPTED_PEM.toByteArray(Charsets.UTF_8)
        val error = assertThrows(IllegalArgumentException::class.java) {
            PrivateKeyParser.parse(bytes, null)
        }
        assertTrue(error.message.orEmpty().contains("Passphrase"))
    }

    @Test
    fun encryptedKeyWithCorrectPassphraseParses() {
        val bytes = ENCRYPTED_PEM.toByteArray(Charsets.UTF_8)
        assertArrayEquals(bytes, PrivateKeyParser.parse(bytes, "testpass123"))
    }

    @Test
    fun encryptedKeyWithWrongPassphraseThrowsPkcsException() {
        val bytes = ENCRYPTED_PEM.toByteArray(Charsets.UTF_8)
        assertThrows(PKCSException::class.java) {
            PrivateKeyParser.parse(bytes, "wrong-passphrase")
        }
    }

    private companion object {
        const val RSA_PEM = """-----BEGIN PRIVATE KEY-----
MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQD7EJn5jOBXX3zj
NETWw2eC8FM6goPFfWGl8fwXea77+o4zfxkcu5Exwp1fNXQgr6XOgVibPx/Cmcrc
kKdxvqRQNPye4SkWSV7cBoTwpyAJaqqGDQML+MBSQHqUI7b3Il5OdO+FzyhDmDd9
u3Gijr0eothDHaUCEh+HZYPaUr6stMk4iWQP0K6N/D4WazGeBDxgJ1UFNGwM78Wo
lV/iLYKngj1WH7Rf5TSQyzXYHoHFZ8xr9J203ZmFkURB27pQKy4ntQNE1aycf3FP
tw1tLaSt3b0lNy2hnlm8yxUKna6vJ/Cu5J3FKnnrcQzlggKtUroljz0vn04RFHp7
kc1QQLIPAgMBAAECggEAS/ratkiZjieiOnpTiPEq7tf/QBpGeap3tkpU4d/cAnrx
tQj2Vxk2mCoPCUS6h7fQhH3ljFoeqPx1BaorWoN446MdfpGipxF+STUZ32Cck+z5
fUcL0IAv59SGpDVoxkLa6oB+Cm9GfqpexMjI24q6Fj7vFuSuTsGgVA/3Rse617Xn
KeybYXy+O1CxNWCxtF2CT+NBYN+G9mzVYXJIm2neO2w4r06niPi2BuATF5wcMAyc
xJECljgH0bknQzfWgyQTnMh5+qwI6lCb5wC5T4+qcwCGLMrUubAIGEJj24i6cvMH
s1A7Hp/QIK6JqCLVV5oLHOp+pHij6O3R2pV3Sc1v0QKBgQD/O0jCNs9liHxx2Cbr
LJi+9/fWRoIrOz1BaR8bIw2eamy0h/VAuRAZFMqNS5s+g+ws/2FBWPrO8AbgEbwv
k9GW629aDZvLYGDz6zuGLXWj9eyXYCTEK4D2eGtSYtmjMAcSQTci176q2OuSXv2n
gl2xa5oFQ2PE/Vi+sIXZO+RsHwKBgQD70hsWQkA0zRuGpTR0vccSioFtnXRRo15g
Gnk66JcQb7okS2v9zG2+lpwnqLt24jCTIKGLSZgy3DWR+O38vBJBI1i/a8xIEGNp
rm8lYYLCaX2mO865nCf80sTwvgymSXWfrKXGegQ13GX3lwnnRCJ3LrX77ESDncg0
eP8Pf3n8EQKBgGSuAhl6fX1TxaMy3MdQJEDQmBcSYS6kg5lV2kteHHUtDgx4xSnu
1obOSMhL1sVmTLfDVZ3td6JB1LR2yoEKElcyMA6Z56bmMdiGJkjbjdhLnjRoXJh1
gL246rzo+WkB/QgaaaF48WF7iBGJHw4AwuzFwU/qMWT3exZdk68JjSWJAoGAM12Q
GOI6poqP6s8X/BgZ2zZVYD6V03E3dvLvd4yqA7hGh9C6nnJskEu4Xn6UfpN0xQ4K
5ZaFbRpt8vCL2tmh/5duKt2aNbjiDlR+Z2mUeoN6FcZtTH8FyRRVB6Y8fk7Np1xY
FDwfT709L1unsXy8awMkK9btwssUY1+q50ZhY4ECgYEAspoMgZldb7q1IM3zCpQe
w98V333iWkRSrJui1bQS8O6fxpoR9UwSsaEfky4HT4POnUElgvgJAcdzx1dBs2Sx
kUdapWElBeA6wGKBh3ISLhRA2yyarG0Q8gbJlgYjZJABHijC1REeduYkRiUCll/9
i9ZdgfpnIw9EQQv5ZLjuNCY=
-----END PRIVATE KEY-----"""
        const val OPENSSH_PEM = """-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAMwAAAAtzc2gtZW
QyNTUxOQAAACCsRLwfQzrNJ0kYYolbU4aA53HgNBp9H/Z0jYggyDAJPwAAAMjBPKoOwTyq
DgAAAAtzc2gtZWQyNTUxOQAAACCsRLwfQzrNJ0kYYolbU4aA53HgNBp9H/Z0jYggyDAJPw
AAAEDEGI0+IURqEJFqKxr+R7EaEOqMCaR9cBR+dN7w6qQ65KxEvB9DOs0nSRhiiVtThoDn
ceA0Gn0f9nSNiCDIMAk/AAAARHJvb3RAOTY4N2ZiZjk5YjA5NTUwZTZjMjIzMDA5Njg3Mz
JjY2JjYzcxNWExNTk3NDE5MWZlMTZjM2NiMTcwNjliZjhiAQ==
-----END OPENSSH PRIVATE KEY-----"""
        const val ENCRYPTED_PEM = """-----BEGIN ENCRYPTED PRIVATE KEY-----
MIIFNTBfBgkqhkiG9w0BBQ0wUjAxBgkqhkiG9w0BBQwwJAQQEV60YZUhwMLo6DHR
ujS1wgICCAAwDAYIKoZIhvcNAgkFADAdBglghkgBZQMEASoEEGffAHTJnikBl1cy
52o1V0kEggTQ7LCY+iCsaSVPUOJSXgqrub8INKVyPRjxbNFSVT6xRKsg4Ax9fQ/X
3u9IdMyy/8H4gw5wj5KmSmLHTA7eiWdDnONUKFgfhuV9MTS8oe3iwl2T87OWGSqO
MjV4fTIotQ9pn16ffhxqUxAsm4W4SGukwPBmkd5OM1ER0oOcjRSbLpnRMj98leHc
VPuyqLC0/PnOqTqYzVDSKL32WCyEW1u75SwF42KQYaUUmPB62sUWYp3blGCBTyKH
kPJ9ek8icYYFIN2unPXXtlIxhU11n7SEqm0Fdg+lngUZPzeT6mGwUh+7pknGPKVm
PhJcU8iAqgt4yl9DKN7IoZ7AeYVKbcA+f69KEXqKUjWPffBspp3VxSYMfvykCnGF
hbDczLaJXM4OOZzpFgKnggxNKwrf39vZgynLFujYZuXIPaLuYLuluCRHxk2xlNDP
xnFEFc7vDz2cpKyRxmIwEPxD2noJ4/YmVfsaRGbNPzUokoKXF79xwPU08hzAwXzp
9o6N4drI6K91EO56QVqG2GmTFlHIkDOmtwwB+ep92Hkcstl6Z5QJf9/vcQWkmjD5
wB2zQ/h1tZK42xzliuAH+lcbHjPvW1K90K2VLOrupJqe3rV4M+g+V4dgTe9g5KTO
uAC+4X7aynS6ZLSvc49xoEuYr/B+0ngsMQmljYYhu52AZNsnWglBluXCSktDFJLD
vSwqzGiaS+Q0tRjZ3XsNvgH2igeZKULRbf2HUiV82s3NkII59AubcolFdVp2yVtk
EHLMX4cEqUs7tR1IsDoXI94hKzzZh2JouRj2aLRH9f2O8Vrh2dmpF6gMBmfVdfC/
rWBP6jgavbSptyS1C4LlAqAv71/li3XqagK6jQltsNg3/VxrBGk5PxBJLWSuqgB4
kXw19cItbukll9CnxeCxcqQUekenig+iW8JQZQf/XcUeqQMjMfC3wJC8QpTM8TR0
mWKTkRuFHlP/Uce+b+tH9j8ptwHr0zizRBg54Ikmj1/jrBuKL0O8yIStIG6S32ks
E9hqnKw+bmtiYWzEGr58Onz+pi91QLlf40G4d3MeiN4qVYgNvFnNIBsWqs9T+cJx
g1QPZy/RnOCrlJ2ocsPMVahwJHMujmg6meCQmW4xf5c6RyJ3AgFpoUW7kzgSEloz
qceXHefoDO6dzEKdI95GhboEvRT3aZQAGM/SZhQNc54khT1Eb12jaOVep0/H3gG1
+lRoRWQMjpMGAip95BuCCub6T/nqp4X/qSz8QR59XaF/ZS8W1uve3X3cC0FuifpZ
m8USeIdw35d8a1b5vojVKGfSYHdkrQafn+dTj1feMO9Op6cwZry4OzFCI9jUymAW
SMGuRBdpnihmcE0wNmi3nE0ZWaxI853WPNiAXeOT4x3JaL7bi6C4cT3ufAcdt/PC
u/TUVHX8vNznCqU3COoaRIzs7IhfhiWL/7PfemNfdzdXhcicp4bXEtV4GoyjsrhD
0utB5st5eOSROEdM87kK61X19jv5pNbqPtfhbbMDSKv/OKkKzzh8uACnim+sK4J5
Yv979GVJfzZwRrMXSovg6xIAW8OXian0l1hw5i4U8W/YgHT9QuUM0Z2LzGglTwOa
x9n/1wlzUFQWmEiEdurXZ1Qq31HzziCBlmVksS/EgwudqGBh2I9mlnU=
-----END ENCRYPTED PRIVATE KEY-----"""
    }
}
