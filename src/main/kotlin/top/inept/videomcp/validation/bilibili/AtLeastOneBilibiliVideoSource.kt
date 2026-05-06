package top.inept.videomcp.validation.bilibili

import jakarta.validation.Constraint
import jakarta.validation.ConstraintValidator
import jakarta.validation.ConstraintValidatorContext
import jakarta.validation.Payload
import jakarta.validation.constraintvalidation.SupportedValidationTarget
import jakarta.validation.constraintvalidation.ValidationTarget
import kotlin.reflect.KClass

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Constraint(validatedBy = [AtLeastOneBilibiliVideoSourceValidator::class])
annotation class AtLeastOneBilibiliVideoSource(
    val message: String = "Either url, aid, or bvid must be provided.",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = []
)

@SupportedValidationTarget(ValidationTarget.PARAMETERS)
class AtLeastOneBilibiliVideoSourceValidator :
    ConstraintValidator<AtLeastOneBilibiliVideoSource, Array<Any?>> {

    override fun isValid(
        value: Array<Any?>?,
        context: ConstraintValidatorContext
    ): Boolean {
        if (value == null || value.size < 3) {
            return false
        }

        val url = value[0] as? String
        val aid = value[1] as? String
        val bvid = value[2] as? String

        return !url.isNullOrBlank() || !aid.isNullOrBlank() || !bvid.isNullOrBlank()
    }
}
