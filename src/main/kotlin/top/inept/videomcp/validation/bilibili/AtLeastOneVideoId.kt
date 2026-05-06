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
@Constraint(validatedBy = [AtLeastOneVideoIdValidator::class])
annotation class AtLeastOneVideoId(
    val message: String = "Either aid or bvid must be provided.",
    val groups: Array<KClass<*>> = [],
    val payload: Array<KClass<out Payload>> = []
)

@SupportedValidationTarget(ValidationTarget.PARAMETERS)
class AtLeastOneVideoIdValidator : ConstraintValidator<AtLeastOneVideoId, Array<Any?>> {

    override fun isValid(
        value: Array<Any?>?,
        context: ConstraintValidatorContext
    ): Boolean {
        if (value == null || value.size < 2) {
            return false
        }

        val aid = value[0] as? String
        val bvid = value[1] as? String

        return !aid.isNullOrBlank() || !bvid.isNullOrBlank()
    }
}