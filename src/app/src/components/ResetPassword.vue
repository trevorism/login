<template>
  <div id="reset" class="grid justify-items-center">
    <header-bar :local="false"></header-bar>
    <div class="grid justify-items-center">
      <h2 class="text-xl font-bold py-6 my-6">Reset Password on Trevorism</h2>
      <div v-if="successMessage === ''" class="mb-2 ml-2 w-80 text-center">
        Confirm below and we will email you a temporary password. Your current password keeps working until you confirm.
      </div>
    </div>
    <div v-if="successMessage === ''" class="border-2 rounded-md w-80">
      <div class="mx-4 mt-4 mb-4 w-full flex justify-between">
        <va-button color="success" :disabled="disabled" @click="invokeButton">
          <va-inner-loading :loading="disabled"> Reset my password </va-inner-loading>
        </va-button>

        <va-button color="danger" :to="{ name: 'Login', params: { guid: guid } }"> Cancel </va-button>
      </div>
    </div>
    <div v-if="successMessage !== ''" class="w-80 text-center">
      {{ successMessage }}
      <va-chip flat class="grid justify-items-center basis-1/4" :to="{ name: 'Login', params: { guid: guid } }">Login</va-chip>
    </div>
    <va-alert v-if="errorMessage.length > 0" class="w-80 text-center" color="danger">{{ errorMessage }}</va-alert>
  </div>
</template>

<script>
import HeaderBar from '@trevorism/ui-header-bar'
import axios from 'axios'

export default {
  name: 'ResetPassword',
  props: ['guid', 'code'],
  components: { HeaderBar },
  data() {
    return {
      disabled: false,
      errorMessage: '',
      successMessage: ''
    }
  },
  methods: {
    invokeButton: function () {
      let request = {
        code: this.code,
        tenantId: this.guid
      }
      this.disabled = true
      this.errorMessage = ''
      axios
        .post('/api/login/reset', request)
        .then(() => {
          this.disabled = false
          this.errorMessage = ''
          this.successMessage = 'Check your email for your temporary password.'
        })
        .catch(() => {
          this.errorMessage = 'This reset link is invalid or has expired. Request a new one.'
          this.successMessage = ''
          this.disabled = false
        })
    }
  }
}
</script>
