package toledosolution.data


/** KU Loket, KU Leuven's own administration. It needs the KU Leuven login. */
object KuLoket {
    private const val HOST = "https://webwsp.aps.kuleuven.be"
    /** The student's own exam schedule. It is empty until KU Leuven publishes it. */
    const val EXAMS = "$HOST/sap/opu/odata/sap/ZC_IER_SRV/EvaluationSet?sap-client=200&\$format=json&\$expand=toLocation"
    /** Without the rooms, in case KU Loket refuses to add them. */
    const val EXAMS_PLAIN = "$HOST/sap/opu/odata/sap/ZC_IER_SRV/EvaluationSet?sap-client=200&\$format=json"

    fun isFeed(address: String) = address.startsWith("$HOST/sap/opu/odata/")
}
